package com.example.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.i18n.tr
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ObsidianVoid

@Composable
fun PortalCoverScreen(
    appLanguage: String = "ru",
    onSetLanguage: (String) -> Unit = {},
    onEnter: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "portal_cover")
    val arrowOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "arrow_bob"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF030705),
                        Color(0xFF0A1A12),
                        Color(0xFF030705)
                    )
                )
            )
            .safeDrawingPadding()
    ) {
        LanguageQuickSwitchRow(
            appLanguage = appLanguage,
            onSetLanguage = onSetLanguage,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_if10_logo),
                contentDescription = "IF10.ai logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(136.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, EmeraldPrimary.copy(alpha = 0.55f), CircleShape)
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = tr(
                    "Добро пожаловать в пространство",
                    "Welcome to your studio"
                ),
                style = MaterialTheme.typography.displayLarge.copy(
                    brush = Brush.linearGradient(
                        listOf(EmeraldPrimary, CobaltSecondary, EmeraldPrimary)
                    )
                ),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = tr(
                    "Мир, где твои истории оживают.\nТвоя студия IF10.ai уже на борту!",
                    "A world where your stories come alive.\nYour IF10.ai studio is ready!"
                ),
                style = MaterialTheme.typography.bodyLarge,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(38.dp))
            Icon(
                imageVector = Icons.Default.ArrowDownward,
                contentDescription = tr("Войти в IF10", "Enter IF10"),
                tint = EmeraldPrimary,
                modifier = Modifier
                    .size(32.dp)
                    .offset(y = arrowOffset.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onEnter,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("enter_portal_button")
            ) {
                Text(tr("Войти в IF10", "Enter IF10"))
            }
        }
    }
}

@Composable
fun AuthScreen(
    authError: String?,
    appLanguage: String = "ru",
    onSetLanguage: (String) -> Unit = {},
    onClearError: () -> Unit,
    onLogin: (String) -> Unit
) {
    var username by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(ObsidianVoid, Color(0xFF0C1813), ObsidianVoid)
                )
            )
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    LanguageQuickSwitchRow(
                        appLanguage = appLanguage,
                        onSetLanguage = onSetLanguage
                    )
                }

                Image(
                    painter = painterResource(id = R.drawable.img_if10_logo),
                    contentDescription = "IF10.ai logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .border(1.dp, EmeraldPrimary.copy(alpha = 0.45f), CircleShape)
                )
                Text(
                    text = "IF10",
                    style = MaterialTheme.typography.headlineLarge,
                    color = EmeraldPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = tr("Вход в локальное пространство", "Sign in to local workspace"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!authError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = authError,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it; onClearError() },
                    label = { Text(tr("Имя пользователя (Логин)", "Username (Login)")) },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_username_input")
                )

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        onLogin(username)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("auth_submit_button"),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Text(tr("Войти", "Sign In"))
                }
            }
        }
    }
}

@Composable
fun LanguageQuickSwitchRow(
    appLanguage: String,
    onSetLanguage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            Icons.Default.Language,
            contentDescription = tr("Язык интерфейса", "Interface language"),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        FilterChip(
            selected = appLanguage == "ru",
            onClick = { onSetLanguage("ru") },
            label = { Text("RU") },
            modifier = Modifier.testTag("language_toggle_ru")
        )
        FilterChip(
            selected = appLanguage == "en",
            onClick = { onSetLanguage("en") },
            label = { Text("EN") },
            modifier = Modifier.testTag("language_toggle_en")
        )
    }
}

