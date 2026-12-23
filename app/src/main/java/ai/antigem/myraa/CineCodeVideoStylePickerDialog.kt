package ai.antigem.myraa

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Standalone plug-and-play Jetpack Compose dialog for ticking video styles/skills
 * (Horror, MahaPauranik, Cinematic Shot Director, Still-to-Film, etc.) in Online,
 * Offline, or Auto mode and generating a complete mood-matched production plan on Submit.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CineCodeVideoStylePickerDialog(
    initialTopic: String = "",
    onDismiss: () -> Unit,
    onSubmitPlan: (CineCodeVideoStylePicker.ProductionPlan) -> Unit
) {
    var selectedIds by remember { mutableStateOf(setOf("cinematic_director")) }
    var topicText by remember { mutableStateOf(initialTopic) }
    var mode by remember { mutableStateOf(CineCodeVideoStylePicker.ExecutionMode.AUTO) }
    var aspect by remember { mutableStateOf(CineCodeVideoStylePicker.AspectChoice.SHORTS_9_16) }
    var voice by remember { mutableStateOf(CineCodeVideoStylePicker.VoiceChoice.SHRIRAM_CLONE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = "वीडियो स्टाइल और स्किल चुनें",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = topicText,
                    onValueChange = { topicText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("वीडियो विषय या स्क्रिप्ट") },
                    placeholder = { Text("जैसे: रात 3 बजे पुरानी हवेली...") },
                    maxLines = 3
                )

                Text(
                    text = "मोड चुनें:",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CineCodeVideoStylePicker.ExecutionMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.labelHi) }
                        )
                    }
                }

                Text(
                    text = "फ़ॉर्मेट:",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CineCodeVideoStylePicker.AspectChoice.entries.forEach { a ->
                        FilterChip(
                            selected = aspect == a,
                            onClick = { aspect = a },
                            label = { Text(a.labelHi) }
                        )
                    }
                }

                Text(
                    text = "आवाज़:",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CineCodeVideoStylePicker.VoiceChoice.entries.forEach { v ->
                        FilterChip(
                            selected = voice == v,
                            onClick = { voice = v },
                            label = { Text(v.labelHi) }
                        )
                    }
                }

                Text(
                    text = "एडिटिंग स्किल्स टिक करें (एक से अधिक चुन सकते हैं):",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                CineCodeVideoStylePicker.AVAILABLE_SKILLS.forEach { skill ->
                    val checked = selectedIds.contains(skill.id)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        tonalElevation = if (checked) 3.dp else 0.dp,
                        onClick = {
                            selectedIds = if (checked && selectedIds.size > 1) {
                                selectedIds - skill.id
                            } else {
                                selectedIds + skill.id
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { wantChecked ->
                                    selectedIds = if (!wantChecked && selectedIds.size > 1) {
                                        selectedIds - skill.id
                                    } else {
                                        selectedIds + skill.id
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = skill.labelHi,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = skill.descriptionHi,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "डिफ़ॉल्ट नियम: बिना स्क्रीन सबटाइटल के साफ़ वीडियो फ़्रेम (9:16) तैयार होगा।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val plan = CineCodeVideoStylePicker.generateProductionPlan(
                        CineCodeVideoStylePicker.VideoStyleSelection(
                            selectedSkillIds = selectedIds,
                            topicOrScript = topicText,
                            mode = mode,
                            aspect = aspect,
                            voice = voice,
                            burnSubtitles = false
                        )
                    )
                    onSubmitPlan(plan)
                }
            ) {
                Text("सबमिट व जनरेट करें")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("रद्द करें")
            }
        }
    )
}
