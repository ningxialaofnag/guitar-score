package com.guitarscore.app.omr

/** Platform SHA-256 for raw asset provenance (64 lowercase hex characters). */
expect fun sha256Hex(bytes: ByteArray): String
