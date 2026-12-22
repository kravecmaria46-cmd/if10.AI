package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.WorldMode
import com.example.ui.i18n.tr
import com.example.ui.theme.LocalAppThemeConfig
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun resolveIconCornerShape(cornerStyle: String, size: Dp): Shape = when (cornerStyle) {
    "circle" -> CircleShape
    "squircle" -> RoundedCornerShape((size * 0.36f).coerceIn(8.dp, 22.dp))
    else -> RoundedCornerShape((size * 0.26f).coerceIn(6.dp, 18.dp))
}

@Composable
fun ThemedIconBox(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = (size * 0.52f).coerceIn(16.dp, 38.dp),
    tintOverride: Color? = null,
    contentDescription: String? = null
) {
    val cfg = LocalAppThemeConfig.current
    val shape = resolveIconCornerShape(cfg.iconCornerShape, size)
    val baseColor = remember(cfg.iconBgColorHex, tintOverride, MaterialTheme.colorScheme.primary) {
        val parsed = cfg.iconBgColorHex.takeIf { it.isNotBlank() }?.let { hex ->
            parseHexColor(hex, Color.Transparent).takeIf { it != Color.Transparent }
        }
        parsed ?: tintOverride ?: Color.Unspecified
    }.let { if (it == Color.Unspecified) MaterialTheme.colorScheme.primary else it }

    val secondaryColor = MaterialTheme.colorScheme.secondary

    val boxModifier = when (cfg.iconBgStyle) {
        "solid" -> modifier
            .size(size)
            .clip(shape)
            .background(baseColor)
        "gradient" -> modifier
            .size(size)
            .clip(shape)
            .background(Brush.linearGradient(listOf(baseColor, secondaryColor)))
        "outline" -> modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f))
            .border(1.5.dp, baseColor.copy(alpha = 0.78f), shape)
        "none" -> modifier
            .size(size)
            .clip(shape)
        else -> modifier // "tinted"
            .size(size)
            .clip(shape)
            .background(baseColor.copy(alpha = 0.18f))
            .border(1.dp, baseColor.copy(alpha = 0.34f), shape)
    }

    val iconTint = when (cfg.iconBgStyle) {
        "solid" -> if (baseColor.luminance() > 0.55f) Color.Black else Color.White
        "gradient" -> Color.White
        else -> baseColor
    }

    Box(
        modifier = boxModifier,
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun PortalAvatar(
    avatarPathOrUrl: String?,
    fallbackGlyph: String,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier,
    fallbackIcon: ImageVector? = null
) {
    val cfg = LocalAppThemeConfig.current
    val model: Any? = remember(avatarPathOrUrl) {
        when {
            avatarPathOrUrl.isNullOrBlank() -> null
            avatarPathOrUrl.startsWith("http://") || avatarPathOrUrl.startsWith("https://") -> avatarPathOrUrl
            else -> File(avatarPathOrUrl)
        }
    }

    val resolvedIcon: ImageVector? = fallbackIcon ?: when (fallbackGlyph) {
        "✦" -> Icons.Default.AutoAwesome
        "◌" -> Icons.Default.Person
        "⊙" -> Icons.Default.Public
        "⌂" -> Icons.Default.MeetingRoom
        else -> null
    }

    if (model != null) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.38f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = model,
                contentDescription = "Avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else if (resolvedIcon != null) {
        ThemedIconBox(
            icon = resolvedIcon,
            size = size,
            iconSize = (size * 0.48f).coerceIn(16.dp, 36.dp),
            modifier = modifier
        )
    } else {
        val shape = resolveIconCornerShape(cfg.iconCornerShape, size)
        val baseColor = cfg.iconBgColorHex.takeIf { it.isNotBlank() }?.let { hex ->
            parseHexColor(hex, MaterialTheme.colorScheme.primary)
        } ?: MaterialTheme.colorScheme.primary
        val bgAlpha = if (cfg.iconBgStyle == "solid") 0.92f else if (cfg.iconBgStyle == "none") 0f else 0.20f
        val textTint = if (cfg.iconBgStyle == "solid" && baseColor.luminance() > 0.55f) Color.Black
        else if (cfg.iconBgStyle == "solid") Color.White else baseColor
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(baseColor.copy(alpha = bgAlpha))
                .let {
                    if (cfg.iconBgStyle != "none") it.border(1.dp, baseColor.copy(alpha = 0.38f), shape) else it
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = fallbackGlyph,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = textTint
            )
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ThemedIconBox(
                icon = icon,
                size = 64.dp,
                iconSize = 32.dp
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Button(onClick = onAction, modifier = Modifier.testTag("empty_action_button")) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun IconLabelRow(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    textStyle: TextStyle = MaterialTheme.typography.titleMedium,
    iconSize: Dp = 18.dp,
    spacing: Dp = 8.dp
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
        Text(
            text = text,
            style = textStyle,
            color = textColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun WorldMode.vectorIcon(): ImageVector = when (this) {
    WorldMode.SANDBOX -> Icons.Default.Explore
    WorldMode.STORY -> Icons.Default.AutoStories
    WorldMode.SCENARIO -> Icons.Default.Groups
}

@Composable
fun ImagePickerField(
    currentPathOrUrl: String,
    onPathOrUrlChange: (String) -> Unit,
    onPickImageUri: suspend (android.net.Uri) -> String?,
    label: String = tr("Аватар / обложка (URL или файл)", "Avatar / Cover (URL or file)"),
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = onPickImageUri(uri)
                if (saved != null) onPathOrUrlChange(saved)
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = currentPathOrUrl,
            onValueChange = onPathOrUrlChange,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedButton(
            onClick = {
                launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("pick_image_button")
        ) {
            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                if (currentPathOrUrl.isBlank()) tr("Выбрать изображение из галереи", "Pick image from gallery")
                else tr("Изменить изображение из галереи", "Change image from gallery")
            )
        }
    }
}

@Composable
fun <T> DropdownPicker(
    label: String,
    selectedLabel: String,
    options: List<Pair<T, String>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = {
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            },
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { expanded = true }
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        onSelected(value)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun SearchBarField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun ConfirmDeleteDialog(
    title: String,
    message: String,
    confirmLabel: String = tr("Удалить", "Delete"),
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = { Text(message) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = Color.White
                )
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Отмена", "Cancel"))
            }
        }
    )
}

fun formatTimestamp(ts: Long, pattern: String = "dd.MM HH:mm"): String {
    return runCatching {
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ts))
    }.getOrDefault("")
}

@Composable
fun MessageActionChip(
    icon: ImageVector,
    label: String? = null,
    contentDescription: String,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        border = BorderStroke(
            0.75.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (label != null) 9.dp else 8.dp,
                vertical = 6.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = accentColor,
                modifier = Modifier.size(15.dp)
            )
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = textColor,
                    maxLines = 1
                )
            }
        }
    }
}
