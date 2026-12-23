package com.nexora.quickai.memory

import com.nexora.quickai.db.Memory
import com.nexora.quickai.db.Message
import com.nexora.quickai.db.NexoraRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lightweight local memory: no extra model requests or embedding service. */
class MemoryManager(private val repository: NexoraRepository) {
    private val stopWords = setOf("the", "and", "for", "with", "what", "which", "how", "who",
        "where", "that", "this", "about", "you", "your", "have", "does", "can", "could",
        "would", "should", "remember", "please", "tell", "know", "from")
    private val sensitive = Regex(
        "(?i)password|passcode|api[-_ ]?key|token|secret|private key|credit card|bank account|\\bpin\\b|\\botp\\b|address|phone number|\\bhealth\\b|diagnos|medication|\\bemail\\b|\\b(?:\\d[ -]?){8,}\\b|@"
    )
    private fun words(text: String) = text.lowercase().split(Regex("\\W+"))
        .filter { it.length >= 3 && it !in stopWords }.toSet()

    suspend fun getRelevantMemories(query: String): List<Memory> = withContext(Dispatchers.IO) {
        val lower = query.lowercase()
        if (listOf("don't use memory", "do not use memory", "ignore memory").any { lower.contains(it) }) {
            return@withContext emptyList()
        }
        val keys = words(query)
        val all = repository.getAllMemoriesOnce().filter { it.fact.length <= 200 && !sensitive.containsMatchIn(it.fact) }
        val recall = lower.contains("remember about me") || lower.contains("know about me") || lower.contains("my memories")
        val chosen = if (recall) all.sortedByDescending { it.updatedAt }.take(3)
        else all.map { it to words(it.fact).intersect(keys).size }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Memory, Int>> { it.second }.thenByDescending { it.first.updatedAt })
            .take(3).map { it.first }
        chosen.forEach { repository.recordMemoryAccess(it.id) }
        chosen
    }

    // Save explicit remember requests and short first-person preferences. Conservative
    // by design: do not infer personal facts from assistant responses.
    suspend fun rememberFromUser(message: Message) = withContext(Dispatchers.IO) {
        try {
            val text = message.content.trim()
            if (text.length !in 8..200 || text.contains('\n') || text.endsWith("?") ||
                sensitive.containsMatchIn(text)) return@withContext
            val explicit = text.startsWith("remember that ", ignoreCase = true)
            val isPreference = text.startsWith("I prefer ", ignoreCase = true)
            if (!explicit && !isPreference) return@withContext
            val fact = if (explicit) text.substring("remember that ".length).trim() else text
            if (fact.isBlank() || repository.getAllMemoriesOnce().any { it.fact.equals(fact, true) }) return@withContext
            repository.insertMemory(Memory.create(fact, if (isPreference) "preference" else "general", 0.95f, message.id))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Memory must not prevent the chat response from being displayed.
        }
    }
}
