package com.mijian.keepass.autofill

import android.content.Intent
import android.os.Bundle
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.core.vault.searchFuzzy
import com.mijian.keepass.core.vault.sortedByOrder
import com.mijian.keepass.platform.android.AndroidVaultSession
import com.mijian.keepass.platform.android.AppPreferences
import com.mijian.keepass.platform.android.DatabaseRecord
import com.mijian.keepass.platform.android.DatabaseStore
import com.mijian.keepass.platform.android.applyScreenSecurity
import com.mijian.keepass.ui.components.EmptyState
import com.mijian.keepass.ui.components.EntryIcon
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.screens.UnlockContent
import com.mijian.keepass.ui.theme.BrandGradientBlue
import com.mijian.keepass.ui.theme.MijianTheme
import com.mijian.keepass.ui.theme.backgroundBrush
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AutofillPickerActivity : FragmentActivity() {

    private var ids: Array<AutofillId> = emptyArray()
    private var types: Array<String> = emptyArray()
    private var fields: List<AutofillField> = emptyList()
    private var packageNameArg: String? = null
    private var webDomainArg: String? = null

    private var unlocking by mutableStateOf(false)
    private var unlockError by mutableStateOf<String?>(null)
    private var snapshot by mutableStateOf<VaultSnapshot?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyScreenSecurity(AppPreferences(this).blockScreenshots)
        enableEdgeToEdge()

        val extras = intent.getBundleExtra(EXTRA_BUNDLE)
        ids = (extras?.getParcelableArray(EXTRA_IDS) ?: intent.getParcelableArrayExtra(EXTRA_IDS))
            ?.mapNotNull { it as? AutofillId }
            ?.toTypedArray()
            ?: emptyArray()
        types = extras?.getStringArray(EXTRA_TYPES)
            ?: intent.getStringArrayExtra(EXTRA_TYPES)
            ?: emptyArray()
        packageNameArg = extras?.getString(EXTRA_PACKAGE) ?: intent.getStringExtra(EXTRA_PACKAGE)
        webDomainArg = extras?.getString(EXTRA_DOMAIN) ?: intent.getStringExtra(EXTRA_DOMAIN)

        val structure = extras?.getParcelable(EXTRA_STRUCTURE) as? android.app.assist.AssistStructure
        val parsedForm = structure?.let { AutofillParser.parse(it) }
        fields = parsedForm?.fields ?: ids.mapIndexedNotNull { index, id ->
            types.getOrNull(index)
                ?.let { runCatching { AutofillFieldType.valueOf(it) }.getOrNull() }
                ?.let { AutofillField(id, it) }
        }
        parsedForm?.packageName?.let { packageNameArg = it }
        parsedForm?.webDomain?.let { webDomainArg = it }

        if (fields.isEmpty()) {
            finish()
            return
        }

        if (AndroidVaultSession.isUnlocked) {
            lifecycleScope.launch {
                snapshot = runCatching { AndroidVaultSession.snapshot() }.getOrNull()
            }
        }

        setContent {
            MijianTheme {
                val activeSnapshot = snapshot
                if (activeSnapshot != null) {
                    PickerPane(
                        snapshot = activeSnapshot,
                        packageName = packageNameArg,
                        webDomain = webDomainArg,
                        onPick = { entry -> completeWith(entry) },
                        onClose = { finish() }
                    )
                } else {
                    val record = remember { DatabaseStore(this).currentVault() }
                    if (record == null) {
                        NoDatabasePane(onClose = { finish() })
                    } else {
                        UnlockContent(
                            record = record,
                            unlocking = unlocking,
                            error = unlockError,
                            onBack = { finish() },
                            closeIcon = true,
                            autoTriggerBiometric = true,
                            onUnlock = { password, keyFile -> unlock(record, password, keyFile) }
                        )
                    }
                }
            }
        }
    }

    private fun unlock(record: DatabaseRecord, password: String, keyFileData: ByteArray?) {
        if (unlocking) return
        unlocking = true
        unlockError = null
        lifecycleScope.launch {
            val passwordChars = password.toCharArray()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidVaultSession.unlock(record, passwordChars, keyFileData)
                }.also {
                    passwordChars.fill('\u0000')
                }
            }
            unlocking = false
            result.onSuccess { snapshot = it }
                .onFailure { unlockError = "无法解锁：密码或密钥文件不正确" }
        }
    }

    private fun completeWith(entry: EntryItem) {
        lifecycleScope.launch {
            val password = runCatching { AndroidVaultSession.readPassword(entry.id) }.getOrNull()
            val dataset = try {
                AutofillDatasetFactory.build(this@AutofillPickerActivity, entry, password, fields)
            } finally {
                password?.fill('\u0000')
            }
            if (dataset == null) {
                Toast.makeText(
                    this@AutofillPickerActivity,
                    "该条目没有可填充的账号或密码",
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            val fillResponse = android.service.autofill.FillResponse.Builder()
                .addDataset(dataset)
                .build()
            setResult(
                RESULT_OK,
                Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, fillResponse)
            )
            Toast.makeText(
                this@AutofillPickerActivity,
                "已选择账号，请点击建议完成填充",
                Toast.LENGTH_SHORT
            ).show()
            finish()
        }
    }

    companion object {
        const val EXTRA_BUNDLE = "com.mijian.keepass.extra.AUTOFILL_BUNDLE"
        const val EXTRA_STRUCTURE = "com.mijian.keepass.extra.ASSIST_STRUCTURE"
        const val EXTRA_IDS = "com.mijian.keepass.extra.AUTOFILL_IDS"
        const val EXTRA_TYPES = "com.mijian.keepass.extra.AUTOFILL_TYPES"
        const val EXTRA_PACKAGE = "com.mijian.keepass.extra.PACKAGE"
        const val EXTRA_DOMAIN = "com.mijian.keepass.extra.DOMAIN"
    }
}

@Composable
private fun PickerPane(
    snapshot: VaultSnapshot,
    packageName: String?,
    webDomain: String?,
    onPick: (EntryItem) -> Unit,
    onClose: () -> Unit
) {
    val allEntries = remember(snapshot) { snapshot.entries.sortedByOrder() }
    val matchedEntries = remember(allEntries, packageName, webDomain) {
        allEntries.filter { AutofillMatcher.matches(it, packageName, webDomain) }
    }
    var query by remember { mutableStateOf("") }
    val source = if (matchedEntries.isNotEmpty()) matchedEntries else allEntries
    val visible = remember(source, allEntries, query) {
        if (query.isBlank()) source else allEntries.searchFuzzy(query)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircleButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onClose
            )
            Spacer(Modifier.weight(1f))
            Text(text = "自动填充", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(40.dp))
        }

        Spacer(Modifier.height(22.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(BrandGradientBlue))
                .padding(20.dp)
        ) {
            Column {
                Text(
                    text = "选择要填充的账号",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "为 ${packageName ?: webDomain ?: "当前应用"} 填充",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("搜索条目（支持模糊与拼音）") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline
            )
        )
        Spacer(Modifier.height(10.dp))

        if (matchedEntries.isEmpty()) {
            Text(
                text = "未找到与该应用匹配的条目，已显示全部条目。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }

        if (visible.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Search,
                title = "没有可填充的条目",
                message = "请先在密鉴中导入数据库并添加账号密码。"
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visible, key = { it.id }) { entry ->
                    MijianCard(
                        onClick = { onPick(entry) },
                        contentPadding = 14.dp
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EntryIcon(
                                entry = entry,
                                customIcons = snapshot.customIcons,
                                size = 46.dp,
                                corner = 14.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.title.ifBlank { "未命名条目" },
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = entry.username.ifBlank { entry.url },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "填充",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
                                    .clickable { onPick(entry) }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoDatabasePane(onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconCircleButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onClose
            )
        }
        Spacer(Modifier.weight(1f))
        EmptyState(
            icon = Icons.Rounded.Search,
            title = "尚未设置密码库",
            message = "请先打开密鉴设置你的密码库，再回来使用自动填充。"
        )
        Spacer(Modifier.weight(1f))
    }
}
