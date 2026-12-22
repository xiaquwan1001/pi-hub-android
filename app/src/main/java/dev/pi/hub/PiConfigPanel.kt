package dev.pi.hub

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 主机详情页「模型与网关」段（client-pi-config-r1；意图 B-PI-1 的 Android 渲染层）。
 *
 * 数据流：进段拉一次 [AppViewModel.loadPiConfigFor]（按 hostId，非激活主机走自己的 configFor）；
 * 展示 [PiConfigSummary] 的脱敏行；保存时用纯函数 [buildGatewayRequest] 校验（带当前 rev）后
 * 调 [AppViewModel.savePiGatewayFor]。
 *
 * 安全：
 * - API Key 输入框永远是空白初值（`remember` 而非 `rememberSaveable`，不进 Bundle/Prefs/UiState），
 *   用 [PiFieldRow] 的 `secret = true`（`PasswordVisualTransformation`），保存成功后清空；
 * - 403（非 operator）只显示授权引导，不显示编辑控件；
 * - OAuth 仅信息行（无 onClick/可点假登录），提示到主机终端执行 `pi auth login` / `/login`。
 */
@Composable
internal fun PiConfigSection(vm: AppViewModel, st: UiState, hostId: String) {
    val c = LocalPiColors.current
    val view = st.piConfig.takeIf { st.piConfigHostId == hostId }
    val summary = view?.summary
    val loading = st.piConfigLoading && st.piConfigHostId == hostId
    val saving = st.piConfigSaving && st.piConfigHostId == hostId
    val error = st.piConfigError.takeIf { st.piConfigHostId == hostId }
    val forbidden = st.piConfigForbidden && st.piConfigHostId == hostId
    val notice = st.piConfigNotice.takeIf { st.piConfigHostId == hostId }
    val noticeIsError = st.piConfigNoticeError
    val rows = summary?.rows.orEmpty()

    LaunchedEffect(hostId) { vm.loadPiConfigFor(hostId) }

    var selectedId by remember(hostId) { mutableStateOf<String?>(null) }
    LaunchedEffect(hostId, rows) {
        if (selectedId == null || rows.none { it.id == selectedId }) {
            selectedId = rows.firstOrNull()?.id
        }
    }
    val selected = rows.firstOrNull { it.id == selectedId }
    var providerInput by remember(hostId, selected?.id) { mutableStateOf(selected?.id.orEmpty()) }
    val providerTrim = providerInput.trim()
    val existingRow = rows.firstOrNull { it.id == providerTrim }
    val targetIsCustom = existingRow == null || existingRow.kind == PI_CONFIG_KIND_CUSTOM

    // 表单初值随当前 provider / 最新摘要刷新；key 输入始终空白且不落 saveable。
    var baseUrlInput by remember(hostId, selected?.id, selected?.baseUrl) {
        mutableStateOf(selected?.baseUrl.orEmpty())
    }
    var apiInput by remember(hostId, selected?.id, selected?.api) {
        mutableStateOf(selected?.api.orEmpty())
    }
    var modelsInput by remember(hostId, selected?.id) { mutableStateOf("") }
    var apiKeyInput by remember(hostId, selected?.id) { mutableStateOf("") }
    var clearKey by remember(hostId, selected?.id) { mutableStateOf(false) }
    var formErrors by remember(hostId, selected?.id) { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(st.piConfigSavedTick, hostId) {
        if (st.piConfigSavedTick > 0) {
            apiKeyInput = ""
            clearKey = false
            formErrors = emptyList()
        }
    }

    SectionLabel(t("piConfig.sectionTitle"))
    HintText(t("piConfig.hint"))
    PiCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            PiTextButton(
                text = if (loading) t("piConfig.loading") else t("piConfig.refresh"),
                onClick = { vm.loadPiConfigFor(hostId, force = true) },
                enabled = !loading && !saving,
            )
        }

        if (forbidden) {
            HintText(t("piConfig.error.forbidden"), tone = HintTone.Danger)
        } else {
            if (loading && view == null) HintText(t("piConfig.loading"))
            if (error != null && view == null) HintText(error, tone = HintTone.Danger)

            if (summary != null) {
                if (!summary.available) {
                    HintText(t(PI_CONFIG_UNAVAILABLE_KEY), tone = HintTone.Warn)
                } else {
                    if (summary.defaults.provider.isNotBlank() || summary.defaults.model.isNotBlank()) {
                        HintText(
                            t(
                                "piConfig.defaults",
                                "provider" to summary.defaults.provider.ifBlank { t("piConfig.none") },
                                "model" to summary.defaults.model.ifBlank { t("piConfig.none") },
                            ),
                            tone = HintTone.Body,
                            mono = true,
                        )
                    }
                    summary.warnings.forEach { warning -> HintText(warning, tone = HintTone.Warn) }
                    if (rows.isEmpty()) HintText(t("piConfig.empty"))

                    rows.forEach { row ->
                        val isSelected = row.id == selected?.id
                        val isDefault = row.id == summary.defaults.provider
                        val sourceLabel = when (row.keySource) {
                            "auth" -> t("piConfig.sourceAuth")
                            "models" -> t("piConfig.sourceModels")
                            "env" -> t("piConfig.sourceEnv")
                            else -> t("piConfig.sourceNone")
                        }
                        val keyColor = when (row.keyState) {
                            PI_CONFIG_KEY_CONFIGURED -> c.success
                            PI_CONFIG_KEY_MISSING -> c.warn
                            else -> c.secondary
                        }
                        PiClickableRow(
                            onClick = { selectedId = row.id },
                            background = if (isSelected) c.primary.copy(alpha = 0.08f) else Color.Transparent,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        row.name,
                                        fontSize = 14.sp,
                                        color = c.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (isDefault) {
                                        Spacer(Modifier.width(SettingsDimens.GapRow))
                                        Badge(t("piConfig.defaultBadge"), c.primary)
                                    }
                                }
                                Text(
                                    row.id,
                                    fontSize = 12.sp,
                                    color = c.secondary,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    row.baseUrl,
                                    fontSize = 12.sp,
                                    color = c.onBackground,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                HintText(
                                    t(
                                        "piConfig.providerMeta",
                                        "api" to row.api.ifBlank { t("piConfig.none") },
                                        "count" to row.modelsCount,
                                        "source" to sourceLabel,
                                    ),
                                )
                            }
                            Spacer(Modifier.width(SettingsDimens.GapRow))
                            Column(horizontalAlignment = Alignment.End) {
                                Badge(t(row.keyLabelKey), keyColor)
                                if (row.kind == PI_CONFIG_KIND_CUSTOM) Badge(t("piConfig.kindCustom"), c.secondary)
                                if (!row.writable) Badge(t("piConfig.readOnlyBadge"), c.secondary)
                            }
                        }
                        HorizontalDivider(color = c.outline.copy(alpha = 0.6f))
                    }

                    if (selected != null || rows.isEmpty()) {
                        val row = existingRow ?: selected
                        if (row != null) {
                            val authKindLabel = when (row.authKind) {
                                "api_key" -> t("piConfig.authApiKey")
                                "oauth" -> t("piConfig.authOauth")
                                else -> t("piConfig.authNone")
                            }
                            HintText(
                                t(
                                    "piConfig.authLabel",
                                    "kind" to authKindLabel,
                                    "state" to if (row.authReady) t("piConfig.authReady") else t("piConfig.authNotReady"),
                                ),
                            )
                        }
                        if (row != null && !row.writable) {
                            HintText(t("piConfig.readOnlyHint"), tone = HintTone.Warn)
                        } else {
                            val keyPlaceholder = when (row?.keyState) {
                                PI_CONFIG_KEY_CONFIGURED -> t("piConfig.keyPlaceholderConfigured")
                                PI_CONFIG_KEY_MISSING -> t("piConfig.keyPlaceholderMissing")
                                else -> t("piConfig.keyPlaceholderUnknown")
                            }
                            PiFieldRow(
                                label = t("piConfig.provider"),
                                value = providerInput,
                                onChange = {
                                    providerInput = it
                                    formErrors = emptyList()
                                },
                                placeholder = "custom.pi-gateway",
                                mono = true,
                            )
                            PiFieldRow(
                                label = t("piConfig.baseUrl"),
                                value = baseUrlInput,
                                onChange = {
                                    baseUrlInput = it
                                    formErrors = emptyList()
                                },
                                placeholder = t("piConfig.baseUrlPlaceholder"),
                                mono = true,
                                maxLines = 3,
                            )
                            PiFieldRow(
                                label = t("piConfig.apiKey"),
                                value = apiKeyInput,
                                onChange = {
                                    apiKeyInput = it
                                    formErrors = emptyList()
                                },
                                placeholder = keyPlaceholder,
                                secret = true,
                            )
                            HintText(t("piConfig.keyHint"))
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = SettingsDimens.RowMinHeight),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = clearKey,
                                    onCheckedChange = {
                                        clearKey = it
                                        formErrors = emptyList()
                                    },
                                    enabled = !saving,
                                )
                                Spacer(Modifier.width(SettingsDimens.GapInner))
                                Text(t("piConfig.clearKey"), fontSize = 14.sp, color = c.onBackground)
                            }
                            if (targetIsCustom) {
                                PiFieldRow(
                                    label = t("piConfig.api"),
                                    value = apiInput,
                                    onChange = {
                                        apiInput = it
                                        formErrors = emptyList()
                                    },
                                    placeholder = t("piConfig.apiPlaceholder"),
                                    mono = true,
                                )
                                PiFieldRow(
                                    label = t("piConfig.models"),
                                    value = modelsInput,
                                    onChange = {
                                        modelsInput = it
                                        formErrors = emptyList()
                                    },
                                    placeholder = t("piConfig.modelsPlaceholder"),
                                    mono = true,
                                )
                                HintText(t("piConfig.modelsHint"))
                            }
                            formErrors.forEach { key -> HintText(t(key), tone = HintTone.Danger) }
                            PrimaryButton(
                                text = if (saving) t("piConfig.saving") else t("piConfig.save"),
                                enabled = !saving,
                                onClick = {
                                    val modelParts = modelsInput
                                        .split(',', '\n', '\r', '\t', ' ')
                                        .map { it.trim() }
                                        .filter { it.isNotEmpty() }
                                    val form = linkedMapOf<String, Any?>(
                                        "rev" to view?.rev.orEmpty(),
                                        "provider" to providerTrim,
                                        "baseUrl" to baseUrlInput,
                                        "apiKey" to apiKeyInput,
                                        "clearKey" to clearKey,
                                    )
                                    if (targetIsCustom) {
                                        form["api"] = apiInput
                                        form["models"] =
                                            if (modelsInput.isBlank()) null
                                            else modelParts.map { linkedMapOf("id" to it) }
                                    }
                                    val plan = buildGatewayRequest(form)
                                    if (plan.ok && plan.request != null) {
                                        formErrors = emptyList()
                                        vm.savePiGatewayFor(hostId, plan.request)
                                    } else {
                                        formErrors = plan.errors
                                    }
                                },
                            )
                        }
                    }
                }
            }
            if (error != null && view != null) HintText(error, tone = HintTone.Danger)
            if (notice != null) {
                HintText(notice, tone = if (noticeIsError) HintTone.Danger else HintTone.Success)
            }
        }

        HorizontalDivider(color = c.outline.copy(alpha = 0.6f))
        Column(Modifier.fillMaxWidth()) {
            Text(
                t("piConfig.oauth.title"),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = c.secondary,
            )
            HintText(t("piConfig.oauth.note"))
            HintText(t("piConfig.oauth.reserved"), tone = HintTone.Secondary)
        }
    }
}
