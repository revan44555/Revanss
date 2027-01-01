package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkflowStepsTest {
    @Test
    fun startsByPickingAnApk() {
        assertEquals(WorkflowStep.PICK_APK, WorkflowSteps.next(false, false, false, false))
    }

    @Test
    fun afterInspectionTheNextStepIsPreparingThePatch() {
        assertEquals(WorkflowStep.PREPARE_PATCH, WorkflowSteps.next(true, false, true, false))
    }

    @Test
    fun withoutAFolderTheNextStepIsPickingOne() {
        assertEquals(WorkflowStep.PICK_FOLDER, WorkflowSteps.next(true, true, false, false))
    }

    @Test
    fun withAFolderAndAPreparedPatchTheNextStepIsExport() {
        assertEquals(WorkflowStep.EXPORT, WorkflowSteps.next(true, true, true, false))
    }

    @Test
    fun afterExportTheWorkflowIsDone() {
        assertEquals(WorkflowStep.DONE, WorkflowSteps.next(true, true, true, true))
    }
}
