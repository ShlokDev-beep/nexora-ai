# NEXORA AI ProGuard Rules

# Keep Room entities and DAOs
-keep class com.nexora.quickai.db.** { *; }

# Keep Markwon
-keep class io.noties.markwon.** { *; }

# Keep OkHttp
-keep class okhttp3.** { *; }
-keep class okio.** { *; }

# Keep Kotlinx Serialization
-keep class kotlinx.serialization.** { *; }

# Keep Coroutines
-keep class kotlinx.coroutines.** { *; }

# Keep Gson (used by NimApiClient)
-keep class com.google.gson.** { *; }

# Keep AndroidX Room
-keep class androidx.room.** { *; }

# Keep ViewModel
-keep class androidx.lifecycle.** { *; }

# Keep Compose
-keep class androidx.compose.** { *; }

# Keep Material3
-keep class androidx.compose.material3.** { *; }

# Keep our API models
-keep class com.nexora.quickai.api.** { *; }

# Keep memory manager
-keep class com.nexora.quickai.memory.** { *; }

# Keep service classes
-keep class com.nexora.quickai.service.** { *; }

# Keep MainActivity and SettingsActivity
-keep class com.nexora.quickai.MainActivity { *; }
-keep class com.nexora.quickai.SettingsActivity { *; }
-keep class com.nexora.quickai.NexoraVoiceInputActivity { *; }

# Keep ViewModel
-keep class com.nexora.quickai.ui.NexoraOverlayViewModel { *; }