package com.pasarguard.vpn.ui.screens.servers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.VpnServer
import com.pasarguard.vpn.ui.components.DeepSpaceBackground
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@Composable
internal fun EndpointScreen(source: VpnServer, tester: EndpointTester, onRestore: (VpnServer) -> Unit, close: () -> Unit) {
    val colors = PasarGuardTheme.colors
    val scope = rememberCoroutineScope()
    val canChangeAddress = source.supportsEndpointTest()
    var masque by remember { mutableStateOf(!canChangeAddress) }
    var profile by remember { mutableStateOf("") }
    var checkingProfile by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val hosts = remember(input) {
        input.lineSequence().map { it.trim().removeSurrounding("[", "]") }
            .filter { it.isNotEmpty() }.distinct().toList()
    }
    val valid = hosts.size in 1..6 && hosts.all(::validEndpoint)
    var running by remember { mutableStateOf(false) }
    var recovering by remember { mutableStateOf(false) }
    var restored by remember { mutableStateOf<EndpointResult?>(null) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<EndpointResult?>(null) }
    val results = remember { mutableStateMapOf<String, EndpointResult?>() }
    BackHandler { if (!saving) close() }
    DeepSpaceBackground {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.endpoint_title), Modifier.weight(1f),
                    color = colors.textPrimary, style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = close, enabled = !saving) { Text(stringResource(R.string.endpoint_close)) }
            }
            Column(Modifier.fillMaxWidth().background(
                Brush.linearGradient(listOf(colors.heroEnd.copy(alpha = .32f), colors.glassSurface)),
                RoundedCornerShape(24.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Router, null, tint = colors.textPrimary)
                Text(source.name, color = colors.textPrimary, style = MaterialTheme.typography.titleMedium)
                Text("${source.address} · ${source.port}  /  ${source.transportLabel} · TLS",
                    color = colors.textSecondary)
                if (remember(source.address) { CloudflareNetwork.contains(source.address) }) {
                    Text(stringResource(R.string.endpoint_cloudflare), color = colors.statusConnected)
                }
                Text(stringResource(R.string.endpoint_hint), color = colors.textPrimary)
            }
            if (canChangeAddress && !masque) OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !running && !saving, onClick = {
                message = 0
                running = true
                recovering = true
                scope.launch {
                    try {
                        restored = tester.recover(source)
                        if (restored == null) message = R.string.endpoint_no_backup
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        message = R.string.endpoint_failed
                    } finally {
                        running = false
                        recovering = false
                    }
                }
            }) {
                Text(stringResource(if (recovering) R.string.endpoint_searching else R.string.endpoint_recover))
            }
            FilterChip(
                selected = masque, enabled = canChangeAddress && !running && !saving,
                onClick = { masque = !masque; message = 0; profile = "" },
                label = { Text(stringResource(R.string.masque_mode)) }
            )
            if (masque) {
                Text(stringResource(R.string.masque_help), color = colors.textSecondary)
                OutlinedTextField(
                    value = profile, onValueChange = { profile = it; message = 0 },
                    modifier = Modifier.fillMaxWidth(), enabled = !running && !saving,
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                    label = { Text("masque://") }
                )
                Button(modifier = Modifier.fillMaxWidth(), enabled = !running && !saving && profile.isNotBlank(),
                    onClick = {
                        running = true
                        checkingProfile = true
                        message = 0
                        scope.launch {
                            try {
                                selected = tester.testMasque(source, profile)
                                if (selected == null) message = R.string.endpoint_failed
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: IllegalArgumentException) {
                                message = R.string.masque_invalid
                            } catch (_: Exception) {
                                message = R.string.endpoint_failed
                            } finally {
                                checkingProfile = false
                                running = false
                            }
                        }
                    }) {
                    if (checkingProfile) CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current)
                    else Text(stringResource(R.string.masque_test))
                }
            }
            if (message != 0) Text(stringResource(message), color = colors.textPrimary)
            if (!masque) {
                OutlinedTextField(
                    value = input, onValueChange = {
                        input = it.take(1600)
                        results.clear()
                        message = 0
                    }, enabled = !running && !saving, modifier = Modifier.fillMaxWidth(),
                    minLines = 3, maxLines = 6, shape = RoundedCornerShape(18.dp),
                    textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                    isError = input.isNotBlank() && !valid,
                    label = { Text(stringResource(R.string.endpoint_label)) },
                    supportingText = { Text(stringResource(R.string.endpoint_limit)) }
                )
                Button(modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    enabled = valid && !running && !saving, onClick = {
                        results.clear()
                        message = 0
                        running = true
                        scope.launch {
                            try {
                                for (host in hosts) {
                                    ensureActive()
                                    results[host] = try {
                                        tester.test(source, host)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) { null }
                                }
                            } finally { running = false }
                        }
                    }) {
                    Text(if (running && !recovering) stringResource(R.string.endpoint_progress, results.size, hosts.size)
                        else stringResource(R.string.endpoint_test))
                }
                if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
                for (host in hosts.filter { it in results }.sortedBy { results[it]?.delay ?: Int.MAX_VALUE }) {
                    val result = results[host]
                    Surface(shape = RoundedCornerShape(18.dp), color = colors.glassSurface) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(host, color = colors.textPrimary)
                                Text(result?.let { "HTTPS  ·  ${it.delay} ms" } ?: stringResource(R.string.endpoint_failed),
                                    color = if (result != null) colors.statusConnected else colors.statusDanger)
                            }
                            if (result != null) TextButton(enabled = !running && !saving,
                                onClick = { selected = result }) { Text(stringResource(R.string.endpoint_save)) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(96.dp))
        }
    }
    restored?.let { match ->
        AlertDialog(onDismissRequest = { restored = null },
            title = { Text(stringResource(R.string.endpoint_recover)) },
            text = { Text(stringResource(R.string.endpoint_restore_confirm, match.server.address, match.delay)) },
            dismissButton = { TextButton(onClick = { restored = null }) { Text(stringResource(android.R.string.cancel)) } },
            confirmButton = {
                Button(onClick = {
                    restored = null
                    onRestore(match.server)
                }) { Text(stringResource(android.R.string.ok)) }
            })
    }
    selected?.let { result ->
        AlertDialog(onDismissRequest = { selected = null },
            title = { Text(stringResource(R.string.endpoint_save)) },
            text = {
                Text(if (masque) stringResource(R.string.masque_confirm, result.delay)
                    else stringResource(R.string.endpoint_confirm, source.address, result.server.address))
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(android.R.string.cancel)) } },
            confirmButton = {
                Button(onClick = {
                    selected = null
                    saving = true
                    scope.launch {
                        try {
                            val inserted = tester.save(result)
                            if (masque) {
                                profile = ""
                                onRestore(result.server)
                            } else {
                                message = if (inserted) R.string.endpoint_saved else R.string.endpoint_exists
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            message = R.string.endpoint_error
                        } finally { saving = false }
                    }
                }) { Text(stringResource(android.R.string.ok)) }
            })
    }
}
