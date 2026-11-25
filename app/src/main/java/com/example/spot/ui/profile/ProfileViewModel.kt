package com.example.spot.ui.profile

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.spot.R
import com.example.spot.data.FoodSpotRepository
import com.example.spot.data.auth.AuthRepository
import com.example.spot.data.auth.DeleteAccountResult
import com.example.spot.data.auth.Reauthentication
import com.example.spot.data.auth.SignInMethod
import com.example.spot.data.profile.ProfileName
import com.example.spot.data.profile.ProfileRepository
import com.example.spot.data.saved.SavedSpotsRepository
import com.example.spot.data.saved.existingSavedSpots
import com.example.spot.di.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One cell of the stats card. Add more to [ProfileUiState.stats] later (Visits, Reviews...). */
@Immutable
data class ProfileStat(
    val value: Int,
    /** Plural label: "Favorite"/"Favorites" on screen, and the spoken "3 favorites". */
    @param:PluralsRes val label: Int,
    @param:PluralsRes val spoken: Int,
)

/** Where Delete account is. Null = no dialog. */
sealed interface DeleteStep {
    /** "Delete your account?" with the warning. */
    data object Confirm : DeleteStep

    /** Password accounts sign in again here; [error] is a string resource ("That password isn't right"). */
    data class Password(@param:StringRes val error: Int? = null) : DeleteStep

    /** Signing in again and deleting; the dialog shows progress and can't be dismissed. */
    data class Working(val withPassword: Boolean) : DeleteStep

    /** It didn't work; nothing was deleted (or the user can try again to finish). */
    data class Failed(@param:StringRes val message: Int) : DeleteStep
}

@Immutable
data class ProfileUiState(
    val name: String = ProfileName.Guest,
    val handle: String = ProfileName.handle(ProfileName.Guest),
    val initials: String = ProfileName.initials(ProfileName.Guest),
    val isGuest: Boolean = true,
    val stats: List<ProfileStat> = listOf(ProfileStat(0, R.plurals.profile_stat_favorites, R.plurals.profile_stat_favorites_spoken)),
)

class ProfileViewModel(
    private val profile: ProfileRepository,
    savedSpots: SavedSpotsRepository,
    foodSpots: FoodSpotRepository,
    private val auth: AuthRepository,
    /** Outlives this ViewModel: signing out removes the Profile screen (and this ViewModel) at once. */
    private val signOutScope: CoroutineScope,
) : ViewModel() {

    val uiState: StateFlow<ProfileUiState> = combine(
        profile.displayName,
        savedSpots.existingSavedSpots(foodSpots), // same flow as Saved Places, so the counts match
    ) { name, saved ->
        ProfileUiState(
            name = name,
            handle = ProfileName.handle(name),
            initials = ProfileName.initials(name),
            isGuest = name == ProfileName.Guest,
            stats = listOf(ProfileStat(saved.size, R.plurals.profile_stat_favorites, R.plurals.profile_stat_favorites_spoken)),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    fun saveName(name: String) {
        viewModelScope.launch { profile.setDisplayName(name) }
    }

    /** SpotRoot then shows Sign In with a fresh app behind it; nothing from this account stays on screen. */
    fun signOut() {
        signOutScope.launch { auth.signOut() }
    }

    /** Compose state, like the sign-in screens: the dialogs read it directly. */
    var deleteStep by mutableStateOf<DeleteStep?>(null)
        private set

    fun startDelete() {
        deleteStep = DeleteStep.Confirm
    }

    /** After the warning: password accounts type their password; Google accounts pick their account again. */
    fun continueDelete(activityContext: Context?) {
        when (auth.currentSignInMethod()) {
            SignInMethod.Password -> deleteStep = DeleteStep.Password()
            SignInMethod.Google ->
                if (activityContext != null) runDelete(Reauthentication.Google(activityContext))
                else deleteStep = DeleteStep.Failed(R.string.delete_msg_failed)
            null -> deleteStep = null
        }
    }

    fun deleteWithPassword(password: String) {
        if (password.isEmpty()) {
            deleteStep = DeleteStep.Password(R.string.auth_error_password_empty)
            return
        }
        runDelete(Reauthentication.Password(password))
    }

    fun dismissDelete() {
        if (deleteStep !is DeleteStep.Working) deleteStep = null
    }

    private fun runDelete(reauthentication: Reauthentication) {
        if (deleteStep is DeleteStep.Working) return // double tap
        val withPassword = reauthentication is Reauthentication.Password
        deleteStep = DeleteStep.Working(withPassword)
        viewModelScope.launch {
            deleteStep = when (auth.deleteAccount(reauthentication)) {
                DeleteAccountResult.Deleted -> null // the app is already switching to Sign In
                DeleteAccountResult.Cancelled -> null
                DeleteAccountResult.WrongPassword -> DeleteStep.Password(R.string.delete_msg_wrong_password)
                DeleteAccountResult.WrongAccount -> DeleteStep.Failed(R.string.delete_msg_wrong_account)
                DeleteAccountResult.Offline -> DeleteStep.Failed(R.string.delete_msg_offline)
                DeleteAccountResult.TooManyRequests -> DeleteStep.Failed(R.string.auth_msg_too_many)
                DeleteAccountResult.Failed -> DeleteStep.Failed(R.string.delete_msg_failed)
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                ProfileViewModel(
                    AppGraph.profileRepository, AppGraph.savedSpotsRepository, AppGraph.foodSpotRepository,
                    AppGraph.authRepository, AppGraph.appScope,
                )
            }
        }
    }
}
