package cd.ctm.client.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cd.ctm.client.R
import cd.ctm.client.ui.components.AlertKind
import cd.ctm.client.ui.components.CtmAlertBanner
import cd.ctm.client.ui.components.CtmCard
import cd.ctm.client.ui.components.CtmField
import cd.ctm.client.ui.theme.CtmThemeExt
import cd.ctm.client.ui.theme.JetBrainsMono
import com.ctm.credit.client.login.ClientLoginViewModel
import com.ctm.credit.model.CongoPhone

@Composable
fun LoginOtpScreen(
    vm: ClientLoginViewModel,
    onLoggedIn: () -> Unit,
) {
    val state by vm.state.collectAsState()
    var phoneInput by rememberSaveable { mutableStateOf("") }
    var otpInput by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(state) {
        if (state is ClientLoginViewModel.State.LoggedIn) {
            onLoggedIn()
        }
    }

    val errorState = state as? ClientLoginViewModel.State.Error
    val otpPhone = (state as? ClientLoginViewModel.State.EnterCode)?.phone ?: errorState?.phone
    val isOtpStep = otpPhone != null
    val working = state is ClientLoginViewModel.State.Working
    val normalizedPreview = CongoPhone.normalizeDrcInput(phoneInput)
    val sem = CtmThemeExt.semantic

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 500.dp)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Bannière visuelle CTM Client
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(sem.heroStart, sem.heroEnd),
                        ),
                    ),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_client_hero_1795462589896),
                    contentDescription = stringResource(R.string.hero_banner_desc),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.32f),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        color = sem.heroText.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhoneAndroid,
                                contentDescription = null,
                                tint = sem.heroAccent,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                text = stringResource(R.string.brand_subtitle),
                                style = MaterialTheme.typography.labelMedium,
                                color = sem.heroText,
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineLarge,
                            color = sem.heroText,
                        )
                        Text(
                            text = "Suivi de crédit, Mobile Money & déverrouillage",
                            style = MaterialTheme.typography.bodyMedium,
                            color = sem.heroText.copy(alpha = 0.88f),
                        )
                    }
                }
            }

            CtmCard {
                AnimatedContent(targetState = isOtpStep, label = "otp_step_transition") { inOtp ->
                    if (!inOtp) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = stringResource(R.string.login_title),
                                style = MaterialTheme.typography.headlineMedium,
                            )
                            Text(
                                text = stringResource(R.string.login_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            CtmField(
                                label = stringResource(R.string.login_phone_label),
                                value = phoneInput,
                                onChange = { phoneInput = it },
                                placeholder = stringResource(R.string.login_phone_placeholder),
                                keyboard = KeyboardType.Phone,
                                enabled = !working,
                                testTag = "login_phone_input",
                            )
                            if (normalizedPreview != null) {
                                Text(
                                    text = stringResource(R.string.login_phone_normalized, normalizedPreview),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (errorState != null && errorState.phone == null) {
                                CtmAlertBanner(AlertKind.ERROR, errorState.message)
                            }
                            Button(
                                onClick = { vm.requestCode(phoneInput) },
                                enabled = !working && phoneInput.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("login_send_otp_button"),
                            ) {
                                if (working) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(Modifier.size(8.dp))
                                }
                                Text(stringResource(R.string.login_send_otp))
                            }
                        }
                    } else {
                        val targetPhone = otpPhone ?: normalizedPreview.orEmpty()
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Sms,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = stringResource(R.string.login_otp_title),
                                    style = MaterialTheme.typography.headlineMedium,
                                )
                            }
                            Text(
                                text = stringResource(R.string.login_otp_sent, targetPhone),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            CtmField(
                                label = stringResource(R.string.login_otp_label),
                                value = otpInput,
                                onChange = { input -> otpInput = input.filter { it.isDigit() }.take(8) },
                                placeholder = stringResource(R.string.login_otp_placeholder),
                                keyboard = KeyboardType.Number,
                                enabled = !working,
                                testTag = "login_otp_input",
                            )
                            if (errorState != null) {
                                CtmAlertBanner(AlertKind.ERROR, errorState.message)
                            }
                            Button(
                                onClick = { vm.verifyCode(targetPhone, otpInput) },
                                enabled = !working && otpInput.length >= 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("login_verify_otp_button"),
                            ) {
                                if (working) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(Modifier.size(8.dp))
                                }
                                Text(stringResource(R.string.login_verify_otp))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                OutlinedButton(
                                    onClick = { vm.requestCode(targetPhone) },
                                    enabled = !working,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("login_resend_otp_button"),
                                ) {
                                    Text(stringResource(R.string.login_resend_otp))
                                }
                                TextButton(
                                    onClick = {
                                        otpInput = ""
                                        vm.backToPhone()
                                    },
                                    enabled = !working,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("login_change_phone_button"),
                                ) {
                                    Text(stringResource(R.string.login_change_phone))
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.login_encrypted_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
