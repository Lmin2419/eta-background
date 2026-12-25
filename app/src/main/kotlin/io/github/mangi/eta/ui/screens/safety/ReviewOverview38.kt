package io.github.mangi.eta.ui.screens.safety

import io.github.mangi.eta.R
import org.json.JSONObject

/** Only display known final codes from an archive, never arbitrary string content. */
internal enum class ReviewFinalStatus(val label: Int) {
    DONE(R.string.review_final_completed),
    LOOPING(R.string.review_final_loop),
    NO_CHANGE(R.string.review_final_no_change),
    SENSITIVE(R.string.review_final_sensitive),
    PERMISSION_REQUIRED(R.string.review_final_permission),
    CONFUSED(R.string.review_final_confused),
    STILL_LOADING(R.string.review_final_loading),
    USER_MESSAGE(R.string.review_final_interrupted),
    LIST_END(R.string.review_final_list_end),
    KEYBOARD_BLOCKING(R.string.review_final_keyboard),
    GAVE_UP(R.string.review_final_gave_up),
    LIMIT(R.string.review_final_limit),
    UNREADABLE(R.string.review_final_unreadable),
    MODEL_FAILED(R.string.review_final_model_failed),
    OBSERVE_FAILED(R.string.review_final_observe_failed),
    ACTION_FAILED(R.string.review_final_action_failed),
    UNKNOWN(R.string.review_final_unknown);

    val knownCode: String? get() = name.takeUnless { this == UNKNOWN }

    companion object {
        fun from(value: String): ReviewFinalStatus = entries.firstOrNull {
            it != UNKNOWN && it.name == value
        } ?: UNKNOWN
    }
}

/** The persisted schema records up to 48 steps, not the real number executed. */
internal data class ReviewOverview38(val recordedCount: Int, val finalStatus: ReviewFinalStatus) {
    val reachedRecordingLimit: Boolean get() = recordedCount >= RECORDING_LIMIT

    companion object {
        const val RECORDING_LIMIT = 48

        fun from(task: JSONObject): ReviewOverview38 = ReviewOverview38(
            recordedCount = task.optJSONArray("steps")?.length() ?: 0,
            finalStatus = ReviewFinalStatus.from(task.optString("stop")),
        )
    }
}
