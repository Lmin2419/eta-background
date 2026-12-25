package io.github.mangi.eta.agent.document

import io.github.mangi.eta.R

internal val DocumentFailure.messageRes: Int
    get() = when (this) {
        DocumentFailure.Legacy -> R.string.doc_legacy
        DocumentFailure.Encrypted -> R.string.doc_encrypted
        DocumentFailure.Invalid -> R.string.doc_invalid
        DocumentFailure.Unsupported -> R.string.doc_unsupported
        DocumentFailure.TooLarge -> R.string.doc_large
        DocumentFailure.Unsafe -> R.string.doc_unsafe
        DocumentFailure.OutOfRange -> R.string.doc_range
        DocumentFailure.Unavailable -> R.string.doc_unavailable
    }
