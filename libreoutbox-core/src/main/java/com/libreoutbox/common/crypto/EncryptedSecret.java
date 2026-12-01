// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.crypto;

/**
 * An envelope-encrypted secret: the identifier of the algorithm that encrypted it (so stored values
 * can be migrated to another algorithm later), the id of the key-encryption key, the wrapped data
 * key and the ciphertext.
 */
// Byte arrays are opaque payloads; records of this type are never compared or hashed.
@SuppressWarnings("ArrayRecordComponent")
public record EncryptedSecret(
        String algorithm, String keyId, byte[] wrappedKey, byte[] ciphertext) {}
