# Migration from Open WebUI to NEXORA AI v5

## Overview

NEXORA AI v5 uses a local Room database with a different schema than Open WebUI. This document describes how to transform your existing data.

## Open WebUI Export Format

Open WebUI typically exports conversations as:

```json
{
  "chats": [
    {
      "id": "chat-uuid",
      "title": "Conversation Title",
      "models": ["model-name"],
      "messages": [
        {
          "id": "msg-uuid",
          "parentId": "parent-msg-uuid",
          "role": "user|assistant",
          "content": "Message text",
          "timestamp": 1700000000,
          "model": "model-name"
        }
      ],
      "history": {
        "messages": { "msg-id": { ... } },
        "currentId": "last-msg-id"
      }
    }
  ],
  "memories": [
    {
      "id": "mem-uuid",
      "content": "User fact",
      "metadata": { "category": "preference" }
    }
  ]
}
```

## NEXORA v5 Import Format

```json
{
  "version": 5,
  "exportedAt": 1700000000,
  "chat": {
    "id": "phone_chat",
    "title": "PhoneChat",
    "model": "selected-model-id",
    "createdAt": 1700000000,
    "updatedAt": 1700000000
  },
  "messages": [
    {
      "id": "msg-uuid",
      "chatId": "phone_chat",
      "parentId": "parent-msg-uuid|null",
      "role": "user|assistant",
      "content": "Message text",
      "timestamp": 1700000000,
      "model": "model-name"
    }
  ],
  "memories": [
    {
      "id": "mem-uuid",
      "fact": "User fact",
      "category": "preference|personal|technical|general",
      "confidence": 0.9,
      "sourceMessageId": "msg-uuid|null",
      "createdAt": 1700000000,
      "updatedAt": 1700000000,
      "accessCount": 0,
      "lastAccessed": 0
    }
  ]
}
```

## Migration Steps

### 1. Export from Open WebUI

In Open WebUI:
- Settings → Data → Export Conversations
- Settings → Memory → Export Memories (if available)

Save as `owui_export.json`.

### 2. Transform Script (Python)

```python
#!/usr/bin/env python3
import json
import uuid
from datetime import datetime

with open("owui_export.json") as f:
    data = json.load(f)

# Find the main chat (most recent or named "PhoneChat")
main_chat = None
for chat in data.get("chats", []):
    if chat.get("title") == "PhoneChat":
        main_chat = chat
        break
if not main_chat and data.get("chats"):
    main_chat = max(data["chats"], key=lambda c: c.get("updatedAt", 0))

if not main_chat:
    print("No chats found")
    exit(1)

# Determine model
model = main_chat.get("models", [""])[0] or "meta/llama-3.1-8b-instruct"

# Build messages
messages = []
for msg in main_chat.get("messages", []):
    messages.append({
        "id": msg.get("id", str(uuid.uuid4())),
        "chatId": "phone_chat",
        "parentId": msg.get("parentId") if msg.get("parentId") != "null" else None,
        "role": msg.get("role", "user"),
        "content": msg.get("content", ""),
        "timestamp": int(msg.get("timestamp", datetime.now().timestamp() * 1000)),
        "model": msg.get("model", model)
    })

# Build memories
memories = []
for mem in data.get("memories", []):
    memories.append({
        "id": mem.get("id", str(uuid.uuid4())),
        "fact": mem.get("content", ""),
        "category": mem.get("metadata", {}).get("category", "general"),
        "confidence": 0.8,
        "sourceMessageId": None,
        "createdAt": int(datetime.now().timestamp() * 1000),
        "updatedAt": int(datetime.now().timestamp() * 1000),
        "accessCount": 0,
        "lastAccessed": 0
    })

output = {
    "version": 5,
    "exportedAt": int(datetime.now().timestamp() * 1000),
    "chat": {
        "id": "phone_chat",
        "title": "PhoneChat",
        "model": model,
        "createdAt": int(main_chat.get("createdAt", datetime.now().timestamp() * 1000)),
        "updatedAt": int(main_chat.get("updatedAt", datetime.now().timestamp() * 1000))
    },
    "messages": messages,
    "memories": memories
}

with open("nexora_import.json", "w") as f:
    json.dump(output, f, indent=2)

print(f"Created nexora_import.json with {len(messages)} messages and {len(memories)} memories")
```

Run: `python3 migrate.py`

### 3. Import to NEXORA AI v5

1. Copy `nexora_import.json` to phone
2. Open NEXORA AI → Settings (gear icon)
3. Save JSON in a file and select it using the Android file picker
4. Tap **Import Data**
5. Wait for the success message; reopen the overlay to view migrated data

## Notes

- Only one `PhoneChat` exists — imports replace it
- Memories without category default to `general`
- Confidence defaults to 0.8 for imported memories
- `sourceMessageId` not preserved (Open WebUI doesn't link memories to messages)
- Timestamps converted from seconds to milliseconds if needed

## Manual Alternative

If you prefer not to script:

1. Open `owui_export.json` in editor
2. Copy the `messages` array from your main chat
3. Manually construct the NEXORA format above
4. Select the JSON file in Settings → Import Data