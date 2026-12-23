package com.bringyour.network.ui.bot.programs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.bot.models.PickerScreen
import com.bringyour.network.ui.bot.models.PickerTarget

internal enum class PersonalGallery { Templates, Skills }

/** A picker opened from the composer or Harnesses has no access to the current draft or agent. */
@Composable
internal fun PersonalGalleryPage(
    gallery: PersonalGallery,
    onBack: () -> Unit,
    onTalk: (String) -> Unit,
    viewModel: ProgramsViewModel = hiltViewModel(),
) {
    LifecycleResumeEffect(viewModel) {
        viewModel.show()
        onPauseOrDispose { viewModel.hide() }
    }
    val model = viewModel.model
    val once = remember(viewModel, gallery) { mutableStateOf(false) }
    val ready = model.ui.host == null && model.ui.list is ProgramsPart.Ready
    val templates = model.templates.page
    val skills = model.skills.page
    BackHandler(onBack = onBack)
    LaunchedEffect(gallery, ready, templates, skills) {
        if (!once.value && ready) {
            once.value = true
            when (gallery) {
                PersonalGallery.Templates -> model.templates.open()
                PersonalGallery.Skills -> model.skills.open()
            }
        } else if (once.value && templates == null && skills == null) {
            onBack()
        }
    }
    when {
        gallery == PersonalGallery.Templates && templates != null -> TemplateScreen(templates, model.templates) { task, back, choose ->
            PickerScreen(PickerTarget(task = task, choice = true), onBack = back, onDone = choose)
        }
        gallery == PersonalGallery.Skills && skills != null -> SkillScreen(skills, model.skills, onTalk)
        model.ui.host != null || model.ui.list == ProgramsPart.Failed -> Column {
            Text(stringResource(R.string.programs_failed))
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
        }
        else -> CircularProgressIndicator()
    }
}
