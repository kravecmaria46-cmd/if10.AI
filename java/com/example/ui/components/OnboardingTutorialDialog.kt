package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr

private data class TutorialStep(
    val icon: ImageVector,
    val titleRu: String,
    val titleEn: String,
    val bodyRu: String,
    val bodyEn: String,
    val tipRu: String,
    val tipEn: String
)

private val TUTORIAL_STEPS = listOf(
    TutorialStep(
        icon = Icons.Default.AutoAwesome,
        titleRu = "Добро пожаловать в IF 10",
        titleEn = "Welcome to IF 10",
        bodyRu = "IF 10 — это приватная ролевая и ИИ-студия на вашем устройстве. Ваши персонажи, миры, комнаты, память и чаты хранятся локально.",
        bodyEn = "IF 10 is your private AI & roleplay studio on device. Your characters, worlds, rooms, memory, and chats stay stored locally.",
        tipRu = "Все диалоги можно продолжать в ветках сюжета или перематывать в любой момент.",
        tipEn = "Every conversation supports story branching, archives, and timeline rewind."
    ),
    TutorialStep(
        icon = Icons.Default.Hub,
        titleRu = "Подключение ИИ и локальных моделей",
        titleEn = "Connect Cloud AI or Local Models",
        bodyRu = "Откройте «ИИ-Роутер» в меню, выберите провайдера (Polza.ai, OpenRouter, OpenAI, DeepSeek, Gemini, Groq или Ollama), вставьте API-ключ и нажмите «Проверить и сохранить».",
        bodyEn = "Open AI Router from the menu, choose a preset (Polza.ai, OpenRouter, OpenAI, DeepSeek, Gemini, Groq, or Ollama), paste your API key, and tap Test & Save.",
        tipRu = "Хотите работать полностью офлайн? Скачайте или загрузите .gguf модель в «Библиотеке моделей».",
        tipEn = "Prefer fully offline? Download or import a .gguf model in the Model Library."
    ),
    TutorialStep(
        icon = Icons.Default.Groups,
        titleRu = "Персонажи и перенос из Character.AI",
        titleEn = "Characters & Character.AI Import",
        bodyRu = "Создавайте героев вручную, генерируйте их с помощью ИИ или переносите готовые карточки по ссылке character.ai / c.ai или из .json файла через кнопку «CAI».",
        bodyEn = "Create characters manually, generate drafts with AI, or import cards via character.ai / c.ai links or .json files using the CAI button.",
        tipRu = "Объединяйте персонажей в «Мирах» и групповых «Комнатах» для живых сцен.",
        tipEn = "Connect characters inside Worlds and multi-character Rooms for group scenes."
    ),
    TutorialStep(
        icon = Icons.Default.Palette,
        titleRu = "Темы, фон иконок и язык",
        titleEn = "Themes, Icon Backgrounds & Language",
        bodyRu = "Нажмите на значок палитры в шапке экрана, чтобы выбрать одну из 18 тем, настроить цвет/стиль/форму фона иконок или переключить язык (RU / EN).",
        bodyEn = "Tap the Palette icon in the top bar to switch between 18 themes, customize Icon Background color/style/shape, or change language (RU / EN).",
        tipRu = "В каждом чате также есть своя кнопка палитры для обоев, пузырей и размера шрифта.",
        tipEn = "Each chat also has its own Palette button for custom wallpapers, bubbles, and text size."
    ),
    TutorialStep(
        icon = Icons.Default.SupportAgent,
        titleRu = "Постоянный Помощник IF 10",
        titleEn = "Your Permanent IF 10 Guide",
        bodyRu = "В списке персонажей и чатов всегда закреплён бот «Помощник IF 10». Он заточен только под помощь по приложению и подскажет ответы даже до подключения API-ключа.",
        bodyEn = "A permanent \"IF 10 Guide\" bot is always pinned in your Characters & Chats. It specializes strictly in IF 10 help and works even before you add an API key.",
        tipRu = "Вы можете открыть это обучение снова в любое время из бокового меню или профиля.",
        tipEn = "You can replay this mini-tutorial anytime from the menu drawer or Profile."
    )
)

@Composable
fun OnboardingTutorialDialog(
    onDismiss: () -> Unit,
    onOpenGuideBot: () -> Unit,
    onOpenAiRouter: () -> Unit
) {
    val lang = LocalAppLanguage.current
    var stepIndex by remember { mutableIntStateOf(0) }
    val step = TUTORIAL_STEPS[stepIndex]
    val isLast = stepIndex == TUTORIAL_STEPS.lastIndex

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 520.dp)
                .testTag("onboarding_tutorial_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr(
                            "Мини-обучение • ${stepIndex + 1}/${TUTORIAL_STEPS.size}",
                            "Mini Tutorial • ${stepIndex + 1}/${TUTORIAL_STEPS.size}"
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("onboarding_skip_btn")
                    ) {
                        Text(tr("Пропустить", "Skip"))
                    }
                }

                LinearProgressIndicator(
                    progress = { (stepIndex + 1).toFloat() / TUTORIAL_STEPS.size.toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                )

                Spacer(modifier = Modifier.height(4.dp))

                ThemedIconBox(
                    icon = step.icon,
                    size = 76.dp,
                    iconSize = 38.dp,
                    contentDescription = null
                )

                Text(
                    text = if (lang == "en") step.titleEn else step.titleRu,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = if (lang == "en") step.bodyEn else step.bodyRu,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Default.Lightbulb,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (lang == "en") step.tipEn else step.tipRu,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Step indicator dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TUTORIAL_STEPS.indices.forEach { idx ->
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(if (idx == stepIndex) 22.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx == stepIndex) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                        )
                    }
                }

                if (isLast) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                onOpenGuideBot()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("onboarding_open_guide_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr("Открыть Помощника IF 10", "Open IF 10 Guide"))
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenAiRouter()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("onboarding_open_router_btn")
                        ) {
                            Icon(Icons.Default.Hub, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr("Подключить ИИ-провайдера", "Connect AI Provider"))
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (stepIndex > 0) {
                        OutlinedButton(
                            onClick = { stepIndex-- },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(tr("Назад", "Back"))
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Button(
                        onClick = {
                            if (isLast) onDismiss() else stepIndex++
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("onboarding_next_btn")
                    ) {
                        Text(
                            if (isLast) tr("Начать", "Get Started")
                            else tr("Далее", "Next")
                        )
                        if (!isLast) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
