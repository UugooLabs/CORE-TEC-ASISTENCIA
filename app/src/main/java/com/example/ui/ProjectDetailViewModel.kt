package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferencesStore
import com.example.data.TurbineWorkRepository
import com.example.model.AdminTier
import com.example.model.CollaboratorRole
import com.example.model.HoistReportDefaults
import com.example.model.NewTaskSpec
import com.example.model.Project
import com.example.model.ProjectTask
import com.example.model.ProjectType
import com.example.model.TaskStage
import com.example.model.TaskStageWorkDay
import com.example.model.TaskVoiceNote
import com.example.model.TurbineRangeGenerator
import com.example.model.WorkerProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProjectDetailBundle(
  val project: Project?,
  val tasks: List<ProjectTask>,
  val canEdit: Boolean,
  val isAdmin: Boolean,
  val isOwner: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectDetailViewModel(
  private val repository: TurbineWorkRepository,
  private val preferencesStore: AppPreferencesStore,
  private val currentUserId: String,
  private val currentUserEmail: String,
  private val projectId: String,
) : ViewModel() {

  val detailState: StateFlow<UiState<ProjectDetailBundle>> =
    combine(
      repository.observeProject(currentUserId, projectId),
      repository.observeTasks(currentUserId, currentUserEmail, projectId),
    ) { project, allTasks ->
      val activeTasks = allTasks.filter { !it.deleted }
      ProjectDetailBundle(
        project = project,
        tasks = activeTasks,
        canEdit = project?.canEdit(currentUserEmail, currentUserId) == true,
        isAdmin = project?.isAdmin(currentUserEmail, currentUserId) == true,
        isOwner = project?.isOwner(currentUserId) == true,
      )
    }
      .map<ProjectDetailBundle, UiState<ProjectDetailBundle>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
          .filterIsInstance<FirebaseFirestoreException>()
          .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing project detail", rootError)
        emit(UiState.Error(rootError.localizedMessage ?: "No se pudo cargar el proyecto."))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  val workerProfilesState: StateFlow<List<WorkerProfile>> =
    repository.observeWorkerProfiles(currentUserEmail, includeAdminManaged = true)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val voiceNotesByTaskId: StateFlow<Map<String, List<TaskVoiceNote>>> =
    detailState
      .map { state ->
        val bundle = (state as? UiState.Success)?.data
        val proj = bundle?.project
        if (proj != null && !proj.deleted && proj.resolvedType == ProjectType.POLIPASTO) {
          bundle.tasks.map { it.id } to bundle.tasks
        } else {
          emptyList<String>() to emptyList()
        }
      }
      .distinctUntilChanged { old, new -> old.first == new.first }
      .flatMapLatest { (ids, tasks) ->
        if (ids.isEmpty()) flowOf(emptyMap())
        else repository.observeProjectTaskVoiceNotes(currentUserId, currentUserEmail, projectId, tasks)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyMap(),
      )

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _statusFilter = MutableStateFlow(TaskFilter.ALL)
  val statusFilter: StateFlow<TaskFilter> = _statusFilter.asStateFlow()

  val hideCertified: StateFlow<Boolean> =
    preferencesStore.hideCertifiedProjectIds
      .map { projectId in it }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = false,
      )

  val sortBySecondDateDesc: StateFlow<Boolean> =
    preferencesStore.hoistSortNewestProjectIds
      .map { projectId in it }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = false,
      )

  val collapsedTaskIds: StateFlow<Set<String>> =
    preferencesStore.collapsedTaskIds
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptySet(),
      )

  private val _expandedCleaningTaskIds = MutableStateFlow<Set<String>>(emptySet())
  val expandedCleaningTaskIds: StateFlow<Set<String>> = _expandedCleaningTaskIds.asStateFlow()

  val hoistReportDefaults: StateFlow<HoistReportDefaults> =
    combine(
      detailState,
      preferencesStore.hoistReportDefaultsByProject,
    ) { detailUi, localMap ->
      val proj = (detailUi as? UiState.Success)?.data?.project
      val local = localMap[projectId] ?: HoistReportDefaults()
      HoistReportDefaults(
        managerName = proj?.reportManagerName?.takeIf { it.isNotBlank() } ?: local.managerName,
        recipientEmail = proj?.reportRecipientEmail?.takeIf { it.isNotBlank() } ?: local.recipientEmail,
        ccEmails = proj?.reportCcEmails?.takeIf { it.isNotBlank() } ?: local.ccEmails,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
      initialValue = HoistReportDefaults(),
    )

  val savedReportProcedures: StateFlow<List<String>> =
    preferencesStore.savedReportProcedures
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  private val _feedbackMessage = MutableStateFlow<String?>(null)
  val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

  private val _isSaving = MutableStateFlow(false)
  val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

  private var reportCloudSyncJob: Job? = null

  fun setSearchQuery(query: String) {
    _searchQuery.value = query
  }

  fun setStatusFilter(filter: TaskFilter) {
    _statusFilter.value = filter
  }

  fun toggleHideCertified() {
    viewModelScope.launch {
      preferencesStore.toggleHideCertifiedForProject(projectId)
    }
  }

  fun toggleSortBySecondDateDesc() {
    viewModelScope.launch {
      preferencesStore.toggleHoistSortNewestForProject(projectId)
    }
  }

  fun toggleTaskExpanded(taskId: String) {
    val projectType = (detailState.value as? UiState.Success)?.data?.project?.resolvedType
    if (projectType == ProjectType.LIMPIEZA) {
      val current = _expandedCleaningTaskIds.value
      _expandedCleaningTaskIds.value = if (taskId in current) current - taskId else current + taskId
      return
    }
    viewModelScope.launch {
      preferencesStore.toggleTaskCollapsed(taskId)
    }
  }

  fun saveHoistReportDefaults(
    managerName: String,
    recipientEmail: String = "",
    ccEmails: String = "",
    flushImmediately: Boolean = false,
  ) {
    val cleanManager = managerName.trim().take(80)
    val cleanRecipient = recipientEmail.trim().take(300)
    val cleanCc = ccEmails.trim().take(500)
    viewModelScope.launch {
      preferencesStore.saveHoistReportDefaultsForProject(
        projectId = projectId,
        managerName = cleanManager,
        recipientEmail = cleanRecipient,
        ccEmails = cleanCc,
      )
    }
    val bundle = currentBundle() ?: return
    val proj = bundle.project ?: return
    if (!bundle.canEdit) return
    if (
      proj.reportManagerName == cleanManager &&
      proj.reportRecipientEmail == cleanRecipient &&
      proj.reportCcEmails == cleanCc
    ) {
      return
    }
    reportCloudSyncJob?.cancel()
    reportCloudSyncJob = viewModelScope.launch {
      if (!flushImmediately) {
        delay(650L)
      }
      repository.updateProjectReportDefaults(
        projectId = projectId,
        managerName = cleanManager,
        recipientEmail = cleanRecipient,
        ccEmails = cleanCc,
      )
    }
  }

  fun addReportProcedure(procedure: String) {
    viewModelScope.launch {
      preferencesStore.addReportProcedure(procedure)
    }
  }

  fun removeReportProcedure(procedure: String) {
    viewModelScope.launch {
      preferencesStore.removeReportProcedure(procedure)
    }
  }

  fun clearFeedback() {
    _feedbackMessage.value = null
  }

  private fun currentBundle(): ProjectDetailBundle? =
    (detailState.value as? UiState.Success)?.data

  private fun currentProject(): Project? = currentBundle()?.project

  private fun currentTasks(): List<ProjectTask> = currentBundle()?.tasks ?: emptyList()

  fun todayFormatted(): String =
    SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date())

  private fun ensureEditable(project: Project?): Boolean {
    if (project == null) return false
    if (!project.canEdit(currentUserEmail, currentUserId)) {
      _feedbackMessage.value = "Modo Invitado: solo puedes ver los avances y registrar tu asistencia"
      return false
    }
    return true
  }

  private fun ensureAdminForDelete(project: Project?): Boolean {
    if (project == null) return false
    if (!project.isAdmin(currentUserEmail, currentUserId)) {
      _feedbackMessage.value = "Solo un Administrativo Platinum puede borrar"
      return false
    }
    return true
  }

  private fun ensurePlatinumAdmin(
    project: Project?,
    actionLabel: String = "realizar esta acción",
    isPlatinumOverride: Boolean? = null,
  ): Boolean {
    if (project == null) return false
    val realPlatinum = project.adminTierForEmail(currentUserEmail) == AdminTier.PLATINUM
    val allowed = (isPlatinumOverride ?: realPlatinum) && realPlatinum
    if (!allowed) {
      _feedbackMessage.value = "Solo el Administrativo Platinum puede $actionLabel"
      return false
    }
    return true
  }

  private fun ensurePlatinumOrGoldAdmin(
    project: Project?,
    actionLabel: String = "realizar esta acción",
    isGoldOrPlatinumOverride: Boolean? = null,
  ): Boolean {
    if (project == null) return false
    val realTier = project.adminTierForEmail(currentUserEmail)
    val realAllowed = project.isAdmin(currentUserEmail, currentUserId) && realTier != AdminTier.CORPORATE
    val allowed = (isGoldOrPlatinumOverride ?: realAllowed) && realAllowed
    if (!allowed) {
      _feedbackMessage.value = "Solo Administrativo Platinum o Gold puede $actionLabel"
      return false
    }
    return true
  }

  fun showFeedback(message: String) {
    _feedbackMessage.value = message
  }

  fun addTurbineRange(
    prefix: String,
    start: Int,
    end: Int,
    minDigits: Int,
    stageNames: List<String>,
    isPlatinumOverride: Boolean? = null,
  ) {
    val names = TurbineRangeGenerator.generateNames(prefix, start, end, minDigits)
    addNamedTasks(
      titles = names,
      subtitle = "",
      stageNames = stageNames,
      isPlatinumOverride = isPlatinumOverride,
    )
  }

  fun addNamedTasks(
    titles: List<String>,
    subtitle: String = "",
    stageNames: List<String> = emptyList(),
    isPlatinumOverride: Boolean? = null,
  ) {
    val project = currentProject()
    if (!ensurePlatinumAdmin(project, "agregar turbinas o palas", isPlatinumOverride) || project == null) return

    val cleanTitles = titles.map { it.trim() }.filter { it.isNotEmpty() }.take(200)
    if (cleanTitles.isEmpty()) return

    val existing = currentTasks()
    val specs = cleanTitles.map { title ->
      NewTaskSpec(
        title = title,
        subtitle = subtitle,
        stages = TurbineRangeGenerator.createStagesFromNames(stageNames),
      )
    }

    viewModelScope.launch {
      _isSaving.value = true
      val result = repository.addTasksBatch(project, specs, existing)
      _isSaving.value = false
      result
        .onSuccess {
          val count = specs.size
          _feedbackMessage.value = if (count == 1) "Elemento agregado" else "$count elementos agregados"
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al agregar tareas"
        }
    }
  }

  fun toggleOrSetFirstPartDate(task: ProjectTask, manualDate: String? = null) {
    val project = currentProject()
    if (!ensureEditable(project) || project == null) return
    val tasks = currentTasks()
    val isClearing = manualDate == null && task.firstPartDate.isNotBlank()
    val newFirst = manualDate ?: if (task.firstPartDate.isBlank()) todayFormatted() else ""
    val newSecond = if (isClearing) "" else task.secondPartDate
    val newResult = if (isClearing) "" else task.hoistResult

    viewModelScope.launch {
      val result = repository.updateHoistDates(
        project = project,
        taskId = task.id,
        firstPartDate = newFirst,
        secondPartDate = newSecond,
        hoistResult = newResult,
        allTasks = tasks,
      )
      result.onFailure { error ->
        _feedbackMessage.value = error.localizedMessage ?: "Error al actualizar primera parte"
      }
    }
  }

  fun applySecondPartWithResult(
    task: ProjectTask,
    secondPartDate: String,
    hoistResult: String,
  ) {
    val project = currentProject()
    if (!ensureEditable(project) || project == null) return
    val tasks = currentTasks()
    // Ensure 1st part date is never empty when 2nd part is marked
    val effectiveFirst = task.firstPartDate.ifBlank { secondPartDate }
    viewModelScope.launch {
      val result = repository.updateHoistDates(
        project = project,
        taskId = task.id,
        firstPartDate = effectiveFirst,
        secondPartDate = secondPartDate,
        hoistResult = hoistResult,
        allTasks = tasks,
      )
      result.onFailure { error ->
        _feedbackMessage.value = error.localizedMessage ?: "Error al actualizar segunda parte"
      }
    }
  }

  fun clearSecondPartDate(task: ProjectTask) {
    val project = currentProject()
    if (!ensureEditable(project) || project == null) return
    val tasks = currentTasks()
    viewModelScope.launch {
      val result = repository.updateHoistDates(
        project = project,
        taskId = task.id,
        firstPartDate = task.firstPartDate,
        secondPartDate = "",
        hoistResult = "",
        allTasks = tasks,
      )
      result.onFailure { error ->
        _feedbackMessage.value = error.localizedMessage ?: "Error al actualizar segunda parte"
      }
    }
  }

  fun updateHoistObservation(taskId: String, observation: String) {
    val project = currentProject()
    if (!ensureEditable(project) || project == null) return
    viewModelScope.launch {
      val result = repository.updateHoistObservation(project.id, taskId, observation)
      result.onFailure { error ->
        _feedbackMessage.value = error.localizedMessage ?: "Error al guardar observación"
      }
    }
  }

  fun notifyVoiceNoteFeedback(message: String) {
    _feedbackMessage.value = message
  }

  fun addTaskVoiceNote(
    task: ProjectTask,
    mimeType: String,
    audioBase64: String,
    durationMs: Long,
    onDone: () -> Unit = {},
  ) {
    val project = currentProject()
    if (!ensureEditable(project) || project == null) return
    viewModelScope.launch {
      _isSaving.value = true
      val result = repository.addTaskVoiceNote(
        project = project,
        task = task,
        mimeType = mimeType,
        audioBase64 = audioBase64,
        durationMs = durationMs,
        knownWorkerProfiles = workerProfilesState.value,
      )
      _isSaving.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Nota de voz guardada en ${task.title}"
          onDone()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo guardar la nota de voz"
        }
    }
  }

  fun deleteTaskVoiceNote(taskId: String, noteId: String) {
    val project = currentProject() ?: return
    viewModelScope.launch {
      val result = repository.deleteTaskVoiceNote(project.id, taskId, noteId)
      result
        .onSuccess { _feedbackMessage.value = "Nota de voz eliminada" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo eliminar la nota de voz"
        }
    }
  }

  fun toggleStage(task: ProjectTask, stageId: String) {
    val project = currentProject()
    if (!ensureEditable(project) || project == null) return
    val tasks = currentTasks()
    val today = todayFormatted()
    val updatedStages = task.stages.map { stage ->
      if (stage.stageId == stageId) {
        val nextCompleted = !stage.completed
        stage.copy(
          completed = nextCompleted,
          completedDate = if (nextCompleted) today else "",
        )
      } else {
        stage
      }
    }
    viewModelScope.launch {
      val result = repository.updateTaskStages(project, task, updatedStages, tasks)
      result.onFailure { error ->
        _feedbackMessage.value = error.localizedMessage ?: "Error al actualizar etapa"
      }
    }
  }

  fun updateRepairStageSchedule(
    task: ProjectTask,
    stageId: String,
    completed: Boolean,
    completedDate: String,
    plannedDate: String,
    workDays: List<TaskStageWorkDay>,
    stageCalibratedPercent: Double? = null,
    isGoldOrPlatinumOverride: Boolean? = null,
  ) {
    val project = currentProject()
    if (!ensurePlatinumOrGoldAdmin(project, "editar fechas y calendario de reparación", isGoldOrPlatinumOverride) || project == null) return
    val tasks = currentTasks()
    val today = todayFormatted()
    val updatedStages = task.stages.map { stage ->
      if (stage.stageId == stageId) {
        stage.copy(
          completed = completed,
          completedDate = if (completed) completedDate.trim().ifBlank { today } else "",
          plannedDate = if (!completed) plannedDate.trim() else "",
          workDays = com.example.model.normalizeStageWorkDays(workDays),
          calibratedPercent = com.example.model.normalizeOptionalPercent(stageCalibratedPercent),
        )
      } else {
        stage
      }
    }
    viewModelScope.launch {
      _isSaving.value = true
      val result = repository.updateTaskStages(project, task, updatedStages, tasks)
      _isSaving.value = false
      result
        .onSuccess { _feedbackMessage.value = "Calendario y fechas guardados" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al guardar fechas"
        }
    }
  }

  fun updateRepairPreWorkAndCalibration(
    task: ProjectTask,
    preRepairWorkDays: List<TaskStageWorkDay>,
    calibratedProgressPercent: Double?,
    isGoldOrPlatinumOverride: Boolean? = null,
  ) {
    val project = currentProject()
    if (!ensurePlatinumOrGoldAdmin(project, "calibrar porcentajes o registrar trabajos previos", isGoldOrPlatinumOverride) || project == null) return
    val tasks = currentTasks()
    val cleanPre = com.example.model.normalizeStageWorkDays(preRepairWorkDays)
    val cleanCal = com.example.model.normalizeOptionalPercent(calibratedProgressPercent)
    viewModelScope.launch {
      _isSaving.value = true
      val result = repository.updateTaskStages(
        project = project,
        task = task,
        newStages = task.stages,
        allTasks = tasks,
        preRepairWorkDays = cleanPre,
        calibratedProgressPercent = cleanCal,
        updateCalibrationAndPreWork = true,
      )
      _isSaving.value = false
      result
        .onSuccess { _feedbackMessage.value = "Trabajos previos y calibración guardados" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al guardar calibración"
        }
    }
  }

  fun addStageToTask(
    task: ProjectTask,
    stageName: String,
    isPlatinumOverride: Boolean? = null,
  ) {
    val project = currentProject()
    if (!ensurePlatinumAdmin(project, "agregar etapas o partes", isPlatinumOverride) || project == null) return
    val clean = stageName.trim().take(80)
    if (clean.isEmpty() || task.stages.size >= 30) return
    val tasks = currentTasks()
    val updatedStages = task.stages + TaskStage(
      stageId = UUID.randomUUID().toString().take(12),
      name = clean,
      completed = false,
    )
    viewModelScope.launch {
      val result = repository.updateTaskStages(project, task, updatedStages, tasks)
      result.onFailure { error ->
        _feedbackMessage.value = error.localizedMessage ?: "Error al agregar etapa"
      }
    }
  }

  fun removeStageFromTask(
    task: ProjectTask,
    stageId: String,
    isPlatinumOverride: Boolean? = null,
  ) {
    val project = currentProject()
    if (!ensurePlatinumAdmin(project, "eliminar etapas o partes", isPlatinumOverride) || project == null) return
    val tasks = currentTasks()
    val updatedStages = task.stages.filterNot { it.stageId == stageId }
    viewModelScope.launch {
      val result = repository.updateTaskStages(project, task, updatedStages, tasks)
      result.onFailure { error ->
        _feedbackMessage.value = error.localizedMessage ?: "Error al quitar etapa"
      }
    }
  }

  fun updateRepairBladeDetails(
    task: ProjectTask,
    title: String,
    subtitle: String,
    sortOrder: Long,
    observation: String,
    stages: List<TaskStage>,
    isPlatinumOverride: Boolean? = null,
  ) {
    val project = currentProject()
    if (!ensurePlatinumAdmin(project, "editar datos de la pala", isPlatinumOverride) || project == null) return
    val tasks = currentTasks()
    viewModelScope.launch {
      _isSaving.value = true
      val result = repository.updateRepairBladeDetails(
        project = project,
        task = task,
        title = title,
        subtitle = subtitle,
        sortOrder = sortOrder,
        observation = observation,
        newStages = stages,
        allTasks = tasks,
      )
      _isSaving.value = false
      result
        .onSuccess { _feedbackMessage.value = "Datos de pala actualizados" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al editar datos de la pala"
        }
    }
  }

  fun moveTaskToTrash(
    taskId: String,
    isPlatinumOverride: Boolean? = null,
  ) {
    val project = currentProject()
    if (!ensurePlatinumAdmin(project, "mover turbinas o palas a la papelera", isPlatinumOverride) || project == null) return
    val tasks = currentTasks()
    viewModelScope.launch {
      val result = repository.moveTaskToTrash(project, taskId, tasks)
      result
        .onSuccess { _feedbackMessage.value = "Movido a la papelera" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al mover a la papelera"
        }
    }
  }

  fun inviteCollaborator(
    project: Project,
    email: String,
    role: CollaboratorRole,
    memberDisplayName: String = "",
    memberPhotoUrl: String = "",
    adminTier: AdminTier = AdminTier.NORMAL,
  ) {
    val cleanEmail = email.trim().lowercase(Locale.ROOT)
    val matchingFicha = workerProfilesState.value.firstOrNull { it.normalizedEmail == cleanEmail }
    val resolvedName = memberDisplayName.trim().ifBlank { matchingFicha?.displayName.orEmpty() }
    val resolvedPhoto = memberPhotoUrl.trim().ifBlank { matchingFicha?.photoUrl.orEmpty() }
    val resolvedTier = if (role.isAdminRole) adminTier else AdminTier.NORMAL
    viewModelScope.launch {
      val result = repository.inviteCollaborator(
        project = project,
        inviteEmail = email,
        role = role,
        memberDisplayName = resolvedName,
        memberPhotoUrl = resolvedPhoto,
        adminTier = resolvedTier,
      )
      result
        .onSuccess { _feedbackMessage.value = "Colaborador agregado (${role.shortLabel})" }
        .onFailure { error -> _feedbackMessage.value = error.localizedMessage ?: "No se pudo invitar" }
    }
  }

  fun setCollaboratorRole(
    project: Project,
    targetEmail: String,
    role: CollaboratorRole,
    adminTier: AdminTier = AdminTier.NORMAL,
  ) {
    viewModelScope.launch {
      val result = repository.setCollaboratorRole(project, targetEmail, role, adminTier)
      result
        .onSuccess {
          val suffix = if (role == CollaboratorRole.ADMIN) " · ${adminTier.shortLabel}" else ""
          _feedbackMessage.value = "Rango actualizado: ${role.label}$suffix"
        }
        .onFailure { error -> _feedbackMessage.value = error.localizedMessage ?: "Error al cambiar rango" }
    }
  }

  fun removeCollaborator(project: Project, targetEmail: String) {
    viewModelScope.launch {
      val result = repository.removeCollaborator(project, targetEmail)
      result
        .onSuccess { _feedbackMessage.value = "Colaborador quitado" }
        .onFailure { error -> _feedbackMessage.value = error.localizedMessage ?: "Error al quitar colaborador" }
    }
  }

  fun setCollaboratorAttendanceExempt(
    project: Project,
    targetEmail: String,
    exempt: Boolean,
  ) {
    viewModelScope.launch {
      val result = repository.setCollaboratorAttendanceExempt(project, targetEmail, exempt)
      result
        .onSuccess {
          _feedbackMessage.value = if (exempt) {
            "Integrante exento de asistencia en este proyecto"
          } else {
            "Asistencia reactivada para este integrante"
          }
        }
        .onFailure { error -> _feedbackMessage.value = error.localizedMessage ?: "Error al actualizar exención" }
    }
  }

  fun syncSummaryIfNeeded(project: Project, tasks: List<ProjectTask>) {
    if (project.deleted || !project.canEdit(currentUserEmail, currentUserId)) return
    viewModelScope.launch {
      repository.syncProjectSummaryIfNeeded(project, tasks)
    }
  }

  private companion object {
    const val TAG = "ProjectDetailVM"
    const val STOP_TIMEOUT_MILLIS = 5000L
  }
}
