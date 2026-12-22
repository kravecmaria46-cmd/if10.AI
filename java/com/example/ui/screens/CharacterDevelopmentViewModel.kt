package com.example.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.*
import com.example.data.local.CharacterEntity
import com.example.data.repository.CharacterDevelopmentRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class CharacterDevelopmentUiState(
    val isLoading: Boolean = true,
    val state: CharacterDevelopmentState? = null,
    val character: CharacterEntity? = null,
    val branchId: Long = 0L,
    val statusNotice: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class CharacterDevelopmentViewModel(
    private val repository: CharacterDevelopmentRepository,
    private val userId: Long,
    private val character: CharacterEntity,
    initialBranchId: Long = 0L
) : ViewModel() {

    private val _branchId = MutableStateFlow(initialBranchId)
    private val _statusNotice = MutableStateFlow<String?>(null)

    val uiState: StateFlow<CharacterDevelopmentUiState> = combine(
        _branchId.flatMapLatest { branch -> repository.observeState(userId, character.id, branch) },
        _branchId,
        _statusNotice
    ) { devState, branch, notice ->
        CharacterDevelopmentUiState(
            isLoading = devState == null,
            state = devState,
            character = character,
            branchId = branch,
            statusNotice = notice
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CharacterDevelopmentUiState(isLoading = true, character = character, branchId = initialBranchId)
    )

    init {
        viewModelScope.launch {
            repository.getOrSeedState(userId, character, initialBranchId)
        }
    }

    fun selectBranch(branchId: Long) {
        _branchId.value = branchId
        viewModelScope.launch {
            repository.getOrSeedState(userId, character, branchId)
        }
    }

    fun clearNotice() {
        _statusNotice.value = null
    }

    fun updateSettings(settings: DevelopmentSettings) {
        viewModelScope.launch {
            repository.updateSettings(userId, character, settings)
            _statusNotice.value = "Настройки сохранены"
        }
    }

    fun addOrUpdateBelief(belief: CharacterBelief) {
        viewModelScope.launch {
            repository.saveBelief(userId, belief)
            _statusNotice.value = "Убеждение сохранено"
        }
    }

    fun toggleBeliefLock(belief: CharacterBelief) {
        viewModelScope.launch {
            repository.saveBelief(
                userId,
                belief.copy(isLocked = !belief.isLocked, updatedAt = System.currentTimeMillis()),
                reason = if (!belief.isLocked) "Закреплено от автоизменений" else "Снята блокировка автоизменений"
            )
        }
    }

    fun deleteBelief(id: Long) {
        viewModelScope.launch { repository.deleteBelief(userId, id) }
    }

    fun addOrUpdateValue(value: CharacterValue) {
        viewModelScope.launch {
            repository.saveValue(userId, value)
            _statusNotice.value = "Ценность сохранена"
        }
    }

    fun toggleValueLock(value: CharacterValue) {
        viewModelScope.launch {
            repository.saveValue(
                userId,
                value.copy(isLocked = !value.isLocked, updatedAt = System.currentTimeMillis()),
                reason = if (!value.isLocked) "Ценность закреплена пользователем" else "Снята блокировка ценности"
            )
        }
    }

    fun deleteValue(id: Long) {
        viewModelScope.launch { repository.deleteValue(userId, id) }
    }

    fun addOrUpdateHabit(habit: CharacterHabit) {
        viewModelScope.launch {
            repository.saveHabit(userId, habit)
            _statusNotice.value = "Привычка сохранена"
        }
    }

    fun toggleHabitLock(habit: CharacterHabit) {
        viewModelScope.launch {
            repository.saveHabit(userId, habit.copy(isLocked = !habit.isLocked, updatedAt = System.currentTimeMillis()))
        }
    }

    fun deleteHabit(id: Long) {
        viewModelScope.launch { repository.deleteHabit(userId, id) }
    }

    fun addOrUpdateSkill(skill: CharacterSkill) {
        viewModelScope.launch {
            repository.saveSkill(userId, skill)
            _statusNotice.value = "Навык сохранён"
        }
    }

    fun toggleSkillLock(skill: CharacterSkill) {
        viewModelScope.launch {
            repository.saveSkill(userId, skill.copy(isLocked = !skill.isLocked, updatedAt = System.currentTimeMillis()))
        }
    }

    fun deleteSkill(id: Long) {
        viewModelScope.launch { repository.deleteSkill(userId, id) }
    }

    fun addOrUpdateConflict(conflict: CharacterInternalConflict) {
        viewModelScope.launch {
            repository.saveConflict(userId, conflict)
            _statusNotice.value = "Конфликт сохранён"
        }
    }

    fun toggleConflictResolved(conflict: CharacterInternalConflict) {
        viewModelScope.launch {
            repository.saveConflict(
                userId,
                conflict.copy(
                    isResolved = !conflict.isResolved,
                    resolutionNote = if (!conflict.isResolved) "Отмечено пользователем как разрешённое" else "",
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteConflict(id: Long) {
        viewModelScope.launch { repository.deleteConflict(userId, id) }
    }

    fun approveProposal(proposalId: Long) {
        viewModelScope.launch {
            val ok = repository.approveProposal(userId, proposalId)
            _statusNotice.value = if (ok) "Изменение подтверждено и применено" else "Не удалось применить изменение"
        }
    }

    fun rejectProposal(proposalId: Long) {
        viewModelScope.launch {
            val ok = repository.rejectProposal(userId, proposalId)
            _statusNotice.value = if (ok) "Предложение отклонено" else "Не удалось отклонить"
        }
    }

    class Factory(
        private val repository: CharacterDevelopmentRepository,
        private val userId: Long,
        private val character: CharacterEntity,
        private val branchId: Long = 0L
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CharacterDevelopmentViewModel(repository, userId, character, branchId) as T
        }
    }
}
