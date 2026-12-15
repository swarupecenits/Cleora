package com.swarupchanda.cleora.feature.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.swarupchanda.cleora.R
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.scan.ScanEngine
import com.swarupchanda.cleora.data.scan.ScanTrigger
import com.swarupchanda.cleora.ui.components.BannerTone
import com.swarupchanda.cleora.ui.components.IconBadge
import com.swarupchanda.cleora.ui.components.InfoBanner
import com.swarupchanda.cleora.ui.components.PrimaryButton
import com.swarupchanda.cleora.ui.components.rememberMediaPermissionRequester
import com.swarupchanda.cleora.ui.theme.CleoraThemeColors
import com.swarupchanda.cleora.ui.theme.Spacing
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val access: AccessRepository,
    private val scanEngine: ScanEngine,
) : ViewModel() {
    /** Starts the first scan right away when the user granted access. */
    fun onPermissionResult() {
        if (access.refresh().hasAnyVisualMedia) scanEngine.start(ScanTrigger.MANUAL)
    }
}

@Composable
fun OnboardingScreen(onDone: () -> Unit, viewModel: OnboardingViewModel = hiltViewModel()) {
    val permission = rememberMediaPermissionRequester(
        onResult = {
            viewModel.onPermissionResult()
            onDone()
        },
    )
    val colors = CleoraThemeColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.xxl, vertical = Spacing.xl),
    ) {
        Spacer(Modifier.height(Spacing.xxxl))
        Image(painterResource(R.drawable.ic_cleora_mark), contentDescription = null, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(Spacing.xl))
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.12.em),
        )
        Text(stringResource(R.string.app_tagline), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Spacing.xxxl))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xl)) {
            ValueProp(R.drawable.ic_donut_large, colors.images, R.string.onboarding_point1_title, R.string.onboarding_point1_body)
            ValueProp(R.drawable.ic_content_copy, colors.videos, R.string.onboarding_point2_title, R.string.onboarding_point2_body)
            ValueProp(R.drawable.ic_verified_user, colors.success, R.string.onboarding_point3_title, R.string.onboarding_point3_body)
        }
        Spacer(Modifier.height(Spacing.xxxl))
        InfoBanner(
            text = stringResource(R.string.onboarding_privacy),
            icon = R.drawable.ic_cloud_off,
            tone = BannerTone.INFO,
        )
        Spacer(Modifier.height(Spacing.xl))
        PrimaryButton(
            text = stringResource(R.string.onboarding_allow),
            onClick = permission::request,
            icon = R.drawable.ic_lock,
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.onboarding_not_now))
        }
    }
}

@Composable
private fun ValueProp(icon: Int, tint: androidx.compose.ui.graphics.Color, title: Int, body: Int) {
    Row(verticalAlignment = Alignment.Top) {
        IconBadge(icon, tint)
        Spacer(Modifier.width(Spacing.lg))
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
