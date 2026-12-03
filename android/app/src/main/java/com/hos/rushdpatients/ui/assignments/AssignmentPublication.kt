package com.hos.rushdpatients.ui.assignments

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hos.rushdpatients.R
import com.hos.rushdpatients.data.model.Doctor
import com.hos.rushdpatients.ui.components.UiStrings
import com.hos.rushdpatients.ui.components.failureText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal sealed interface AssignmentPublicationReview {
    val publish: suspend () -> Int

    class Ward(val text: String, override val publish: suspend () -> Int) : AssignmentPublicationReview

    class Registry(
        val doctors: List<Doctor>,
        val summary: String?,
        override val publish: suspend () -> Int
    ) : AssignmentPublicationReview
}

/** A publication attempt follows a completed local save and never owns the saved moves. */
internal class AssignmentPublication(private val scope: CoroutineScope, private val text: UiStrings) {
    var review by mutableStateOf<AssignmentPublicationReview?>(null)
        private set
    var progress by mutableStateOf<Int?>(null)
        private set
    var issue by mutableStateOf<String?>(null)
        private set
    var result by mutableStateOf<Int?>(null)
        private set

    val busy: Boolean get() = progress != null

    fun prepare(build: suspend () -> AssignmentPublicationReview) {
        if (busy || review != null) return
        launch(R.string.ui_progress_prepare_publication, R.string.ui_settings_data_operations_006) {
            review = build()
        }
    }

    fun confirm() {
        if (busy) return
        val captured = review ?: return
        review = null
        launch(R.string.assignment_publication_progress, R.string.assignment_publication_failed) {
            result = captured.publish()
        }
    }

    fun dismissReview() {
        review = null
    }

    fun clearFeedback() {
        issue = null
        result = null
    }

    private fun launch(progressMessage: Int, failureMessage: Int, action: suspend () -> Unit) {
        clearFeedback()
        progress = progressMessage
        scope.launch {
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                issue = failureText(text, error)?.takeIf(String::isNotBlank) ?: text(failureMessage)
            } finally {
                progress = null
            }
        }
    }
}
