package dev.bside.lizhi

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceSheet(model: MusicModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) model.folder(uri)
    }
    val focus = LocalFocusManager.current
    val catalog = model.catalog
    val source = model.source
    var editingRepository by remember { mutableStateOf(false) }
    var repositoryAddress by remember { mutableStateOf(catalog.repo.url) }
    var connectingApi by remember { mutableStateOf(false) }
    var apiAddress by remember { mutableStateOf("") }

    LaunchedEffect(model.repoUpdated) { if (model.repoUpdated) editingRepository = false }

    ModalBottomSheet(
        onDismissRequest = { model.showSource = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Paper, contentColor = Ink
    ) {
        Column(Modifier.padding(horizontal = 22.dp).verticalScroll(rememberScrollState())
            .padding(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Heading("曲库")
                Stitches(Modifier.weight(1f).padding(horizontal = 14.dp).height(4.dp))
                Text("${catalog.indexed} 首  ·  可播放 ${catalog.matched} 首", fontSize = 14.sp, color = Muted)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(catalog.repo.slug, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val subtitle = if (model.repoUpdated) "已更新曲目目录"
                        else if (catalog.repo.slug == RepositoryIndex.DEFAULT_SLUG) "内置 GitHub 曲库"
                        else "GitHub 曲目目录"
                    Text(subtitle, color = if (model.repoUpdated) Red else Muted, fontSize = 12.sp)
                }
                TextButton(enabled = !model.busy, onClick = {
                    repositoryAddress = catalog.repo.url
                    model.sourceError = null
                    editingRepository = true
                }) { Text("更换仓库") }
                TextButton(enabled = !model.busy, onClick = {
                    focus.clearFocus()
                    model.importRepository(catalog.repo.url)
                }) { Text("刷新目录") }
            }
            if (!editingRepository && !connectingApi) {
                model.sourceError?.let { Text(it, fontSize = 14.sp, color = Red) }
                if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Red)
            }
            if (source != null) {
                HorizontalDivider(color = Line)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(model.label.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("此音源 ${catalog.sourcePlayable} 首", color = Muted, fontSize = 12.sp)
                    }
                    TextButton(enabled = !model.busy, onClick = model::reload) { Text("刷新音源") }
                    TextButton(enabled = !model.busy, onClick = model::disconnect) { Text("断开") }
                }
            }
            OutlinedButton({ picker.launch(null) }, Modifier.fillMaxWidth().height(50.dp),
                enabled = !model.busy, shape = RoundedCornerShape(10.dp)) {
                Symbol(Mark.Folder, 20.dp, Ink)
                Spacer(Modifier.width(8.dp))
                Text("选择本地文件夹", fontSize = 16.sp, color = Ink)
            }
            TextButton(enabled = !model.busy, onClick = {
                apiAddress = ""
                model.sourceError = null
                connectingApi = true
            }) {
                Symbol(Mark.Link, 18.dp, Red)
                Spacer(Modifier.width(6.dp))
                Text("连接音乐库 API")
            }
            HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().toggleable(model.bluetoothLyrics, role = Role.Switch,
                onValueChange = model::bluetoothLyrics), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("蓝牙歌词", fontSize = 16.sp)
                    Text("在歌手名后显示当前歌词，部分车机支持", color = Muted, fontSize = 12.sp)
                }
                Switch(checked = model.bluetoothLyrics, onCheckedChange = null)
            }
        }
    }

    if (editingRepository) {
        AlertDialog(
            onDismissRequest = {
                if (!model.busy) {
                    editingRepository = false
                    model.sourceError = null
                }
            },
            containerColor = Paper,
            title = { SourceTitle("更换 GitHub 仓库") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        repositoryAddress,
                        { repositoryAddress = it; model.sourceError = null },
                        Modifier.fillMaxWidth(), enabled = !model.busy, singleLine = true,
                        label = { Text("公开仓库主页") },
                        placeholder = { Text("https://github.com/用户名/仓库名", fontSize = 14.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            if (repositoryAddress.isNotBlank() && !model.busy) {
                                focus.clearFocus()
                                model.importRepository(repositoryAddress.trim())
                            }
                        }),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Text("支持仓库主页、末尾带 .git 的地址或 用户名/仓库名。只读取目录和音频路径，不执行仓库代码。",
                        color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                    if (catalog.repo.slug != RepositoryIndex.DEFAULT_SLUG) {
                        TextButton(enabled = !model.busy, onClick = {
                            focus.clearFocus()
                            model.resetRepository()
                        }) { Text("恢复默认仓库") }
                    }
                    model.sourceError?.let { Text(it, fontSize = 14.sp, color = Red) }
                    if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Red)
                }
            },
            confirmButton = {
                TextButton(enabled = repositoryAddress.isNotBlank() && !model.busy, onClick = {
                    focus.clearFocus()
                    model.importRepository(repositoryAddress.trim())
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(enabled = !model.busy, onClick = {
                    editingRepository = false
                    model.sourceError = null
                }) { Text("取消") }
            }
        )
    }

    if (connectingApi) {
        AlertDialog(
            onDismissRequest = {
                if (!model.busy) {
                    connectingApi = false
                    model.sourceError = null
                }
            },
            containerColor = Paper,
            title = { SourceTitle("连接音乐库 API") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        apiAddress,
                        { apiAddress = it; model.sourceError = null },
                        Modifier.fillMaxWidth(), enabled = !model.busy, singleLine = true,
                        label = { Text("API 地址") },
                        placeholder = { Text("https://example.org/tracks", fontSize = 14.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            if (apiAddress.isNotBlank() && !model.busy) {
                                focus.clearFocus()
                                model.connect(apiAddress.trim())
                            }
                        }),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Text("接口需直接返回带非空 tracks 数组的 JSON。请连接自己信任的 HTTPS 音乐库。",
                        color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                    model.sourceError?.let { Text(it, fontSize = 14.sp, color = Red) }
                    if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Red)
                }
            },
            confirmButton = {
                TextButton(enabled = apiAddress.isNotBlank() && !model.busy, onClick = {
                    focus.clearFocus()
                    model.connect(apiAddress.trim())
                }) { Text("连接") }
            },
            dismissButton = {
                TextButton(enabled = !model.busy, onClick = {
                    connectingApi = false
                    model.sourceError = null
                }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun SourceTitle(text: String) {
    Text(text, fontSize = 22.sp)
}
