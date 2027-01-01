package com.revanss.app.analysis

/** The single next action shown to the user, in the order the workflow requires. */
enum class WorkflowStep { PICK_APK, PREPARE_PATCH, PICK_FOLDER, EXPORT, DONE }

object WorkflowSteps {
    fun next(hasReport: Boolean, patchPrepared: Boolean, hasFolder: Boolean, exported: Boolean): WorkflowStep =
        when {
            !hasReport -> WorkflowStep.PICK_APK
            !patchPrepared -> WorkflowStep.PREPARE_PATCH
            exported -> WorkflowStep.DONE
            !hasFolder -> WorkflowStep.PICK_FOLDER
            else -> WorkflowStep.EXPORT
        }
}
