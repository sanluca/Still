package com.sanluca.still

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.FIVE_RITES_MAX_CADENCE_SEC
import com.sanluca.still.core.FIVE_RITES_MIN_CADENCE_SEC
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.RiteOneMode

@Composable
internal fun GuidedPracticeOptionsDialog(
    activeMode: PracticeMode,
    breathingConfig: BreathingConfig,
    fiveRitesConfig: FiveRitesConfig,
    ttsEnabled: Boolean,
    followUpMeditationSec: Int,
    canEditStructuralOptions: Boolean = true,
    onBreathingConfigChange: (BreathingConfig) -> Unit,
    onFiveRitesConfigChange: (FiveRitesConfig) -> Unit,
    onTtsEnabledChange: (Boolean) -> Unit,
    onFollowUpMeditationSecChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    StillAdaptiveDialog(
        title = stringResource(R.string.dialog_guided_options_title),
        onDismissRequest = onDismiss,
        maxDialogWidth = 460.dp,
        actions = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(stringResource(R.string.button_close))
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Guida vocale offline + Meditazione finale concatenata
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.guided_tts_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.guided_tts_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = ttsEnabled,
                            onCheckedChange = onTtsEnabledChange
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = stringResource(R.string.guided_followup_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(0, 180, 300, 600, 900).forEach { sec ->
                            val label = if (sec == 0) {
                                stringResource(R.string.guided_followup_off)
                            } else {
                                stringResource(R.string.guided_followup_min, sec / 60)
                            }
                            FilterChip(
                                selected = followUpMeditationSec == sec,
                                enabled = canEditStructuralOptions,
                                onClick = { onFollowUpMeditationSecChange(sec) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }

            // 2. Opzioni Respirazione
            if (activeMode == PracticeMode.BREATHING || activeMode == PracticeMode.MEDITATION) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.guided_breathing_pattern_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                BreathingPattern.COHERENT to R.string.breathing_pattern_coherent,
                                BreathingPattern.BOX to R.string.breathing_pattern_box,
                                BreathingPattern.RELAX_4_7_8 to R.string.breathing_pattern_478
                            ).forEach { (pattern, labelRes) ->
                                FilterChip(
                                    selected = breathingConfig.pattern == pattern,
                                    enabled = canEditStructuralOptions,
                                    onClick = {
                                        onBreathingConfigChange(breathingConfig.copy(pattern = pattern))
                                    },
                                    label = { Text(stringResource(labelRes), fontSize = 12.sp) }
                                )
                            }
                        }
                    }
                }
            }

            // 3. Opzioni 5 Riti Tibetani
            if (activeMode == PracticeMode.FIVE_RITES || activeMode == PracticeMode.MEDITATION) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.guided_rite1_mode_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                RiteOneMode.REPS to R.string.guided_rite1_mode_reps,
                                RiteOneMode.TIMED to R.string.guided_rite1_mode_timed,
                                RiteOneMode.SKIP to R.string.guided_rite1_mode_skip
                            ).forEach { (mode, labelRes) ->
                                FilterChip(
                                    selected = fiveRitesConfig.riteOneMode == mode,
                                    enabled = canEditStructuralOptions,
                                    onClick = {
                                        onFiveRitesConfigChange(fiveRitesConfig.copy(riteOneMode = mode))
                                    },
                                    label = { Text(stringResource(labelRes), fontSize = 12.sp) }
                                )
                            }
                        }

                        if (fiveRitesConfig.riteOneMode == RiteOneMode.TIMED) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.guided_rite1_duration_title),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(20, 30, 45, 60).forEach { sec ->
                                    FilterChip(
                                        selected = fiveRitesConfig.riteOneDurationSec == sec,
                                        enabled = canEditStructuralOptions,
                                        onClick = {
                                            onFiveRitesConfigChange(fiveRitesConfig.copy(riteOneDurationSec = sec))
                                        },
                                        label = {
                                            Text(stringResource(R.string.guided_sec_format, sec), fontSize = 12.sp)
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = stringResource(R.string.guided_cadence_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (fiveRitesConfig.repCadenceSec > FIVE_RITES_MIN_CADENCE_SEC) {
                                        onFiveRitesConfigChange(
                                            fiveRitesConfig.copy(repCadenceSec = fiveRitesConfig.repCadenceSec - 1)
                                        )
                                    }
                                },
                                enabled = canEditStructuralOptions && fiveRitesConfig.repCadenceSec > FIVE_RITES_MIN_CADENCE_SEC,
                                modifier = Modifier
                                    .widthIn(min = 48.dp)
                                    .heightIn(min = 38.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("−", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = stringResource(R.string.guided_sec_format, fiveRitesConfig.repCadenceSec),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                            OutlinedButton(
                                onClick = {
                                    if (fiveRitesConfig.repCadenceSec < FIVE_RITES_MAX_CADENCE_SEC) {
                                        onFiveRitesConfigChange(
                                            fiveRitesConfig.copy(repCadenceSec = fiveRitesConfig.repCadenceSec + 1)
                                        )
                                    }
                                },
                                enabled = canEditStructuralOptions && fiveRitesConfig.repCadenceSec < FIVE_RITES_MAX_CADENCE_SEC,
                                modifier = Modifier
                                    .widthIn(min = 48.dp)
                                    .heightIn(min = 38.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("+", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = stringResource(R.string.guided_rest_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0, 10, 15, 20, 30).forEach { sec ->
                                val label = if (sec == 0) {
                                    stringResource(R.string.guided_followup_off)
                                } else {
                                    stringResource(R.string.guided_sec_format, sec)
                                }
                                FilterChip(
                                    selected = fiveRitesConfig.restBetweenRitesSec == sec,
                                    enabled = canEditStructuralOptions,
                                    onClick = {
                                        onFiveRitesConfigChange(fiveRitesConfig.copy(restBetweenRitesSec = sec))
                                    },
                                    label = { Text(label, fontSize = 12.sp) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
