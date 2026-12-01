// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.crypto;

/**
 * Wraps and unwraps the per-secret data keys of envelope encryption with a key-encryption key
 * (KEK). The default implementation uses a local keyring from configuration; private editions may
 * delegate to a cloud KMS. Implementations must authenticate the wrapped key (AEAD) and bind it to
 * {@code context}.
 */
public interface KeyEncryptionProvider {
    /** Wraps a data key; the result records which KEK was used. */
    WrappedKey wrap(byte[] dataKey, byte[] context);

    /** Unwraps a data key produced by {@link #wrap}; fails if the key or context does not match. */
    byte[] unwrap(WrappedKey wrappedKey, byte[] context);

    /** A wrapped data key and the id of the key-encryption key that wrapped it. */
    @SuppressWarnings("ArrayRecordComponent")
    record WrappedKey(String keyId, byte[] ciphertext) {}
}
