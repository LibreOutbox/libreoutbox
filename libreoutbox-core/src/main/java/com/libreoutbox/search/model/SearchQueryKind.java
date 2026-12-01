// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.search.model;

import com.libreoutbox.common.api.SearchTerm;

/** How the quick search classified a query, which decides the lookups it runs. */
public enum SearchQueryKind {
    /** A UUID: exact id lookups of every type (and exact key matches of messages and events). */
    UUID,
    /** An email address or part of one: contact email prefix and exact message recipient. */
    EMAIL,
    /** A single token: keys, external ids, event and message ids and name prefixes. */
    TOKEN,
    /** Several words: campaign name prefixes only. */
    TEXT;

    public static SearchQueryKind of(SearchTerm term) {
        if (term.isUuid()) {
            return UUID;
        }

        if (term.isEmail()) {
            return EMAIL;
        }

        return term.isToken() ? TOKEN : TEXT;
    }
}
