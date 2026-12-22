package com.nexora.quickai.memory

import android.content.Context
import com.nexora.quickai.api.NimApiClient
import com.nexora.quickai.api.NimMessage
import com.nexora.quickai.db.Memory
import com.nexora.quickai.db.NexoraRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

class MemoryManager(
    private val context: Context,
    private val repository: NexoraRepository,
    private val apiClient: NimApiClient,
    private val scope: CoroutineScope,
    private val model: String
) {
    private val memoryExtractionPrompt = """
        You are a memory extraction system for a personal AI assistant. Analyze the conversation and extract enduring, useful facts about the user.
        
        Extract memories in these categories:
        - preference: User likes, dislikes, preferred tools, workflows, settings
        - personal: Non-sensitive background and preferences (only if explicitly shared)
        - technical: User's devices, software, configurations, coding preferences
        - general: Other useful long-term facts
        
        Rules:
        - Only extract facts explicitly stated or clearly implied by the user
        - Do not extract temporary state, one-time events, or speculative information
        - Do not extract passwords, API keys, tokens, secrets, precise addresses, health data, or other sensitive personal information
        - Assign confidence 0.0-1.0 based on clarity and explicitness
        - Avoid duplicates; update existing memories if new info contradicts or refines
        - Return JSON array of objects: {"fact": "...", "category": "...", "confidence": 0.0-1.0}
        
        Conversation:
    """.trimIndent()

    private val memoryRelevancePrompt = """
        You are a memory relevance filter. Given a user query and a list of stored memories, select only memories relevant to answering the query.
        
        Rules:
        - General knowledge questions (e.g., "capital of France", "how to sort a list") should return NO memories
        - Personal questions (e.g., "what's my preferred editor", "where do I live") should return relevant memories
        - Explicit memory requests (e.g., "what do you remember about me") should return all memories
        - Requests to ignore memory (e.g., "don't use memory") should return empty
        - Return JSON array of relevant memory IDs only
        
        Query: {query}
        Memories: {memories}
    """.trimIndent()

    // Extract memories from recent conversation
    fun extractMemoriesFromConversation(messages: List<NimMessage>): kotlinx.coroutines.Job = scope.launch(Dispatchers.IO) {
            try {
                val conversationText = messages
                    .takeLast(20)
                    .map { "${it.role}: ${it.content}" }
                    .joinToString("\n")

                val extractionMessages = listOf(
                    NimMessage("system", memoryExtractionPrompt),
                    NimMessage("user", conversationText)
                )

                val result = apiClient.sendChatNonStream(
                    model = model,
                    messages = extractionMessages
                )

                if (result.isSuccess) {
                    val response = result.getOrNull()
                    val content = response?.choices?.firstOrNull()?.message?.content ?: "[]"
                    parseAndSaveMemories(content)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Silent fail - memory extraction is best effort
            }
    }

    private suspend fun parseAndSaveMemories(jsonContent: String) {
        try {
            val jsonArray = JSONArray(jsonContent.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
            val memories = mutableListOf<Memory>()
            val existingMemories = repository.getAllMemoriesOnce()

            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val fact = obj.optString("fact", "").trim()
                val category = obj.optString("category", "general").trim()
                val confidence = obj.optDouble("confidence", 0.5).toFloat()

                if (fact.isNotBlank() && confidence in 0.5f..1f) {
                    // Check for duplicates/similar memories
                    val isDuplicate = existingMemories.any { existing ->
                        similarity(existing.fact, fact) > 0.85f
                    }

                    if (!isDuplicate) {
                        memories.add(Memory.create(fact, category, confidence))
                    } else {
                        // Update existing with higher confidence if applicable
                        existingMemories.firstOrNull { similarity(it.fact, fact) > 0.85f }?.let { existing ->
                            if (confidence > existing.confidence) {
                                val updated = existing.copy(
                                    fact = fact,
                                    confidence = confidence,
                                    updatedAt = System.currentTimeMillis()
                                )
                                repository.updateMemory(updated)
                            }
                        }
                    }
                }
            }

            if (memories.isNotEmpty()) {
                repository.insertMemories(memories)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Invalid JSON or parsing error - ignore
        }
    }

    // Retrieve relevant memories for a query
    suspend fun getRelevantMemories(query: String, useMemory: Boolean = true): List<Memory> {
        if (!useMemory) return emptyList()
        val normalized = query.lowercase()
        if (listOf("ignore memory", "without memory", "don't use memory", "do not use memory").any { it in normalized }) return emptyList()

        val allMemories = repository.getAllMemoriesOnce()
        if (allMemories.isEmpty()) return emptyList()

        // Quick keyword-based filtering first (lightweight)
        val keywords = extractKeywords(query)
        var candidates = allMemories.filter { memory ->
            keywords.any { kw ->
                memory.fact.contains(kw, ignoreCase = true) ||
                memory.category.contains(kw, ignoreCase = true)
            }
        }

        // If no keyword matches but query seems personal, use all memories
        if (candidates.isEmpty() && isPersonalQuery(query)) {
            candidates = allMemories
        }

        // Limit candidates for LLM relevance check
        candidates = candidates.take(30)

        if (candidates.isEmpty()) return emptyList()

        // Use LLM for final relevance ranking
        return filterWithLLM(query, candidates)
    }

    private suspend fun filterWithLLM(query: String, candidates: List<Memory>): List<Memory> {
        val memoriesJson = JSONArray(candidates.map { mem ->
            JSONObject().apply {
                put("id", mem.id)
                put("fact", mem.fact)
                put("category", mem.category)
                put("confidence", mem.confidence)
            }
        }).toString()

        val prompt = memoryRelevancePrompt
            .replace("{query}", query)
            .replace("{memories}", memoriesJson)

        val messages = listOf(
            NimMessage("system", prompt),
            NimMessage("user", "Select relevant memory IDs.")
        )

        val result = apiClient.sendChatNonStream(
            model = model,
            messages = messages
        )

        if (result.isSuccess) {
            val response = result.getOrNull()
            val content = response?.choices?.firstOrNull()?.message?.content ?: "[]"
            try {
                val relevantIds = JSONArray(content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()).let { array -> List(array.length()) { array.getString(it) } }
                val relevant = candidates.filter { it.id in relevantIds }
                relevant.forEach { repository.recordMemoryAccess(it.id) }
                return relevant
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Fallback: return top candidates by confidence
                return candidates.sortedByDescending { it.confidence }.take(5)
            }
        }
        return candidates.sortedByDescending { it.confidence }.take(5)
    }

    private fun extractKeywords(query: String): List<String> {
        val stopWords = setOf("the", "a", "an", "and", "or", "but", "in", "on", "at", "to", "for", "of", "with", "by", "what", "how", "when", "where", "who", "why", "is", "are", "was", "were", "my", "me", "i", "you", "your", "mine", "do", "does", "did", "can", "could", "would", "should", "will", "what's", "how's")
        return query.lowercase()
            .split(Regex("\\W+"))
            .filter { it.length >= 3 && it !in stopWords }
            .distinct()
    }

    private fun isPersonalQuery(query: String): Boolean {
        val personalPatterns = listOf(
            "my ", "i ", "me ", "mine ", "remember", "recall", "prefer", "like", "dislike",
            "favorite", "usually", "always", "never", "tell me about", "what do you know"
        )
        val lower = query.lowercase()
        return personalPatterns.any { lower.contains(it) }
    }

    private fun similarity(s1: String, s2: String): Float {
        // Simple Jaccard similarity on words
        val words1 = s1.lowercase().split(Regex("\\W+")).filter { it.isNotBlank() }.toSet()
        val words2 = s2.lowercase().split(Regex("\\W+")).filter { it.isNotBlank() }.toSet()
        if (words1.isEmpty() && words2.isEmpty()) return 1f
        if (words1.isEmpty() || words2.isEmpty()) return 0f
        val intersection = words1.intersect(words2).size
        val union = words1.union(words2).size
        return intersection.toFloat() / union
    }

    // Explicit memory operations
    suspend fun addExplicitMemory(fact: String, category: String = "general"): Boolean {
        val existing = repository.getAllMemoriesOnce()
        val isDuplicate = existing.any { similarity(it.fact, fact) > 0.85f }
        if (isDuplicate) return false
        val memory = Memory.create(fact, category, 0.95f)
        repository.insertMemory(memory)
        return true
    }

    suspend fun deleteMemory(id: String) {
        repository.deleteMemory(id)
    }

    suspend fun clearAllMemories() {
        repository.clearAllMemories()
    }
}