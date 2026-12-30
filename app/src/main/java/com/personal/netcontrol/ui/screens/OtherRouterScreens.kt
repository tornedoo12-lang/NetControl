package com.personal.netcontrol.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.personal.netcontrol.data.driver.LocalNetworkClient
import com.personal.netcontrol.data.model.PppoeConfig
import com.personal.netcontrol.data.model.WifiBandConfig
import com.personal.netcontrol.ui.components.*
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.viewmodel.AppUiState
import kotlinx.coroutines.launch
import kotlin.coroutines.resume

@Composable
fun AccessControlScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onBlock: (String) -> Unit,
    onUnblock: (String) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    var showAdd by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTopBar(
                title = "التحكم في الوصول",
                onBack = onBack,
                actions = {
                    RoundIconButton(Icons.Rounded.Add, tint = NcColors.DangerRose, onClick = { showAdd = true })
                    RoundIconButton(Icons.Rounded.Refresh, onClick = onRefresh)
                }
            )
        }
        item {
            GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Security, NcColors.WarningAmber, size = 38.dp)
                    Text(
                        "الحظر يعمل على الواي فاي عبر MAC Filter. الأجهزة التي تستخدم عنوان MAC عشوائي قد تتجاوز الحظر.",
                        color = nc.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }
        if (state.blockedMacs.isEmpty()) {
            item {
                GlassCard(cornerRadius = 22.dp, contentPadding = 28.dp) {
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Shield, null, tint = NcColors.SuccessGreen, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("لا توجد أجهزة محظورة", color = nc.textPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            items(state.blockedMacs) { mac ->
                GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Block, NcColors.DangerRose, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(mac.uppercase(), color = nc.textPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onUnblock(mac) }) {
                            Text("فك الحظر", color = NcColors.SuccessGreen, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var mac by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("إضافة عنوان MAC للحظر", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = mac,
                    onValueChange = { mac = it },
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (mac.isNotBlank()) onBlock(mac.trim())
                    showAdd = false
                }) {
                    Text("حظر", color = NcColors.DangerRose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("إلغاء", color = nc.textSecondary) }
            }
        )
    }
}

@Composable
fun PppoeScreen(
    state: AppUiState,
    onSave: (PppoeConfig) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    var username by remember(state.pppoeConfig) { mutableStateOf(state.pppoeConfig.username) }
    var password by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenTopBar("إعدادات PPPoE", onBack = onBack) }
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Text("مزود الخدمة: ${state.pppoeConfig.serviceName}", color = nc.textPrimary, fontWeight = FontWeight.Bold)
                        Text("VLAN ID: ${state.pppoeConfig.vlanId} • IP: ${state.pppoeConfig.externalIp.ifBlank { "-" }}", color = nc.textSecondary, fontSize = 12.sp)
                    }
                    StatusPill(state.pppoeConfig.status, NcColors.SuccessGreen)
                }
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("اسم مستخدم الاشتراك") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("كلمة مرور الاشتراك (اتركها فارغة إن لم تتغير)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                GradientButton(
                    text = "حفظ إعدادات PPPoE",
                    icon = Icons.Rounded.Save,
                    loading = state.isBusy,
                    onClick = { onSave(state.pppoeConfig.copy(username = username, password = password)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun AdvancedScreen(
    state: AppUiState,
    onReboot: () -> Unit,
    onFactoryReset: () -> Unit,
    onOpenTool: (String) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    var isp by remember { mutableStateOf("تلقائي (WE مصر)") }
    var ispMenu by remember { mutableStateOf(false) }
    var confirmReboot by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenTopBar("إعدادات متقدمة", onBack = onBack) }
        item {
            GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                Text("مزود خدمة الإنترنت (ISP Preset)", color = nc.textSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(nc.cardElevatedColor)
                            .clickable { ispMenu = true }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(isp, color = nc.textPrimary, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Rounded.ArrowDropDown, null, tint = nc.textSecondary)
                    }
                    DropdownMenu(expanded = ispMenu, onDismissRequest = { ispMenu = false }, containerColor = nc.cardElevatedColor) {
                        listOf("تلقائي (WE مصر)", "Vodafone DSL", "Orange DSL", "Etisalat DSL").forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item, color = nc.textPrimary) },
                                onClick = { isp = item; ispMenu = false }
                            )
                        }
                    }
                }
            }
        }
        item {
            SettingsRowCard(
                title = "إعادة تشغيل الراوتر (Reboot)",
                subtitle = "يعيد تشغيل الراوتر بالكامل خلال دقيقة",
                icon = Icons.Rounded.RestartAlt,
                iconTint = NcColors.WarningAmber,
                onClick = { confirmReboot = true }
            )
        }
        item {
            SettingsRowCard(
                title = "إعادة ضبط المصنع",
                subtitle = "احذر: يمسح جميع إعدادات الراوتر الحالية",
                icon = Icons.Rounded.SettingsBackupRestore,
                iconTint = NcColors.DangerRose,
                onClick = { confirmReset = true }
            )
        }
        item {
            SettingsRowCard(
                title = "اختبار السرعة (Fast.com)",
                subtitle = "قياس سرعة الإنترنت عبر Fast.com داخل التطبيق",
                icon = Icons.Rounded.Speed,
                iconTint = NcColors.SuccessGreen,
                onClick = { onOpenTool("speed") }
            )
        }
        item {
            SettingsRowCard(
                title = "اختبار Ping",
                subtitle = "قياس زمن الاستجابة وفقدان الحزم",
                icon = Icons.Rounded.NetworkPing,
                iconTint = NcColors.ElectricBlue,
                onClick = { onOpenTool("ping") }
            )
        }
    }

    if (confirmReboot) {
        AlertDialog(
            onDismissRequest = { confirmReboot = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("إعادة تشغيل الراوتر", color = nc.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("هل تريد بالتأكيد إعادة تشغيل الراوتر الآن؟ سينقطع الإنترنت لمدة دقيقة تقريباً.", color = nc.textSecondary) },
            confirmButton = {
                TextButton(onClick = { confirmReboot = false; onReboot() }) {
                    Text("تأكيد", color = NcColors.DangerRose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReboot = false }) { Text("إلغاء", color = nc.textSecondary) }
            }
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = nc.cardElevatedColor,
            title = { Text("تحذير: إعادة ضبط المصنع!", color = NcColors.DangerRose, fontWeight = FontWeight.Bold) },
            text = { Text("سيتم حذف اسم الشبكة وكلمة المرور وإعدادات الاشتراك والعودة لضبط المصنع. هل أنت متأكد؟", color = nc.textSecondary) },
            confirmButton = {
                TextButton(onClick = { confirmReset = false; onFactoryReset() }) {
                    Text("نعم، أعد الضبط", color = NcColors.DangerRose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("إلغاء", color = nc.textSecondary) }
            }
        )
    }
}

@Composable
fun WifiPowerScreen(
    state: AppUiState,
    onSave: (WifiBandConfig) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    var forceBOnly by remember(state.wifi24) { mutableStateOf(state.wifi24.standard == "802.11b") }
    var txPower by remember(state.wifi24) { mutableIntStateOf(state.wifi24.txPowerPercent) }
    val steps = listOf(20, 40, 60, 80, 100)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { ScreenTopBar("قوة الإشارة والسرعة العامة", onBack = onBack) }
        item {
            GlassCard(cornerRadius = 24.dp, contentPadding = 20.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconBadge(Icons.Rounded.NetworkCheck, if (forceBOnly) NcColors.WarningAmber else NcColors.SuccessGreen, size = 54.dp)
                    Text(
                        if (forceBOnly) "802.11b فقط (محدود)" else "802.11b/g/n (سرعة كاملة)",
                        color = nc.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Text(
                        "هذا الإعداد يؤثر على جميع الأجهزة المتصلة بشبكة 2.4GHz معاً.",
                        color = nc.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }
        item {
            GlassCard(cornerRadius = 20.dp, contentPadding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("تقليل السرعة العامة (وضع b فقط)", color = nc.textPrimary, fontWeight = FontWeight.Bold)
                        Text("يحد سرعة الواي فاي 2.4GHz للحفاظ على الباقة", color = nc.textSecondary, fontSize = 11.sp)
                    }
                    Switch(checked = forceBOnly, onCheckedChange = { forceBOnly = it })
                }
            }
        }
        item {
            GlassCard(cornerRadius = 20.dp, contentPadding = 16.dp) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("قوة إرسال الواي فاي (Tx Power)", color = nc.textPrimary, fontWeight = FontWeight.Bold)
                    Text("$txPower%", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    steps.forEach { step ->
                        val active = txPower == step
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) NcColors.ElectricBlue else nc.cardElevatedColor)
                                .clickable { txPower = step },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("$step%", color = if (active) Color.White else nc.textSecondary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                GradientButton(
                    text = "حفظ الإعدادات",
                    icon = Icons.Rounded.Save,
                    loading = state.isBusy,
                    onClick = {
                        onSave(
                            state.wifi24.copy(
                                standard = if (forceBOnly) "802.11b" else "802.11b/g/n",
                                txPowerPercent = txPower
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private fun buildRouterAutoLoginScript(username: String, password: String, force: Boolean): String {
    val u = org.json.JSONObject.quote(username)
    val p = org.json.JSONObject.quote(password)
    val forceFlag = if (force) "true" else "false"
    return """
        (function() {
            try {
                var FORCE = $forceFlag;
                var USER = $u;
                var PASS = $p;

                function isVisible(el) {
                    if (!el) return false;
                    try {
                        var win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                        var style = win.getComputedStyle ? win.getComputedStyle(el) : null;
                        if (style && (style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity || '1') === 0)) {
                            return false;
                        }
                        if (el.offsetParent !== null) return true;
                        var rects = el.getClientRects ? el.getClientRects() : [];
                        return rects.length > 0;
                    } catch (e) {
                        return false;
                    }
                }

                function collectRoots() {
                    var roots = [];
                    var seenDocs = [];
                    function walkRoot(root) {
                        if (!root || seenDocs.indexOf(root) >= 0) return;
                        seenDocs.push(root);
                        roots.push(root);
                        // Pierce open shadow roots
                        try {
                            var all = root.querySelectorAll ? root.querySelectorAll('*') : [];
                            for (var i = 0; i < all.length && roots.length < 40; i++) {
                                if (all[i].shadowRoot) walkRoot(all[i].shadowRoot);
                            }
                        } catch (e) {}
                        // Recurse into accessible iframes/frames
                        try {
                            var frames = root.querySelectorAll ? root.querySelectorAll('iframe, frame') : [];
                            for (var j = 0; j < frames.length && roots.length < 40; j++) {
                                try {
                                    var fd = frames[j].contentDocument || (frames[j].contentWindow && frames[j].contentWindow.document);
                                    if (fd) walkRoot(fd);
                                } catch (e) {}
                            }
                        } catch (e) {}
                    }
                    walkRoot(document);
                    try {
                        for (var k = 0; k < window.frames.length && roots.length < 40; k++) {
                            try {
                                if (window.frames[k].document) walkRoot(window.frames[k].document);
                            } catch (e) {}
                        }
                    } catch (e) {}
                    return roots;
                }

                function getFieldHints(root, el) {
                    var parts = [
                        el.id || '',
                        el.name || '',
                        el.placeholder || '',
                        el.getAttribute('aria-label') || '',
                        el.getAttribute('formcontrolname') || '',
                        el.getAttribute('ng-model') || '',
                        el.getAttribute('data-testid') || '',
                        el.getAttribute('autocomplete') || ''
                    ];
                    try {
                        if (el.id && root.querySelector) {
                            var lbl = root.querySelector('label[for="' + el.id.replace(/"/g, '') + '"]');
                            if (lbl) parts.push(lbl.innerText || lbl.textContent || '');
                        }
                    } catch (e) {}
                    try {
                        var parent = el.parentElement;
                        for (var depth = 0; depth < 3 && parent; depth++) {
                            var pLbl = parent.querySelector('label, md-input-container > label, .control-label, .mat-form-field-label');
                            if (pLbl) {
                                parts.push(pLbl.innerText || pLbl.textContent || '');
                                break;
                            }
                            parent = parent.parentElement;
                        }
                    } catch (e) {}
                    return parts.join(' ').toLowerCase();
                }

                function setNativeValue(el, val) {
                    if (!el) return;
                    var doc = el.ownerDocument || document;
                    var win = doc.defaultView || window;
                    try { el.focus(); } catch (e) {}
                    try {
                        var proto = win.HTMLInputElement ? win.HTMLInputElement.prototype : window.HTMLInputElement.prototype;
                        var setter = Object.getOwnPropertyDescriptor(proto, 'value');
                        if (setter && setter.set) {
                            setter.set.call(el, val);
                        } else {
                            el.value = val;
                        }
                    } catch (e) {
                        el.value = val;
                    }

                    // Fire clean input + change events (avoid synthetic key/blur storms that confuse maskers)
                    try {
                        if (typeof win.InputEvent === 'function') {
                            el.dispatchEvent(new win.InputEvent('input', { bubbles: true, cancelable: true, data: val, inputType: 'insertText' }));
                        } else {
                            el.dispatchEvent(new Event('input', { bubbles: true }));
                        }
                    } catch (e) {
                        try { el.dispatchEvent(new Event('input', { bubbles: true })); } catch (e2) {}
                    }
                    try { el.dispatchEvent(new Event('change', { bubbles: true })); } catch (e) {}

                    // AngularJS 1.x model sync (Zyxel OPAL V550)
                    try {
                        if (win.angular && win.angular.element) {
                            var ngEl = win.angular.element(el);
                            var ngModel = ngEl.controller && ngEl.controller('ngModel');
                            if (ngModel && ngModel.${'$'}setViewValue) {
                                ngModel.${'$'}setViewValue(val);
                                if (ngModel.${'$'}render) ngModel.${'$'}render();
                            } else {
                                ngEl.val(val);
                                if (ngEl.triggerHandler) {
                                    ngEl.triggerHandler('input');
                                    ngEl.triggerHandler('change');
                                }
                            }
                            var sc = ngEl.scope ? ngEl.scope() : null;
                            if (sc && sc.${'$'}applyAsync) sc.${'$'}applyAsync();
                            else if (sc && sc.${'$'}apply && !sc.${'$'}${'$'}phase) sc.${'$'}apply();
                        }
                    } catch (e) {}

                    // jQuery sync fallback (only if value drifted)
                    try {
                        var jq = win.jQuery || win.${'$'};
                        if (typeof jq === 'function' && el.value !== val) {
                            jq(el).val(val).trigger('input').trigger('change');
                        }
                    } catch (e) {}
                }

                function findFields(roots) {
                    var bestPw = null;
                    var bestUser = null;
                    var bestRoot = null;
                    var totalInputs = 0;
                    var pwCount = 0;
                    var visInputs = [];

                    for (var r = 0; r < roots.length; r++) {
                        var root = roots[r];
                        var inputs = [];
                        try { inputs = root.querySelectorAll('input'); } catch (e) { continue; }
                        totalInputs += inputs.length;

                        for (var i = 0; i < inputs.length; i++) {
                            var el = inputs[i];
                            var type = (el.getAttribute('type') || el.type || 'text').toLowerCase();
                            if (type === 'hidden' || type === 'submit' || type === 'button' || type === 'checkbox' || type === 'radio' || type === 'file') continue;
                            if (el.disabled || el.readOnly) continue;
                            var vis = isVisible(el);
                            var hints = getFieldHints(root, el);
                            var entry = { root: root, el: el, type: type, vis: vis, hints: hints };
                            if (vis) visInputs.push(entry);
                            if (type === 'password') pwCount++;

                            if (!bestPw && (type === 'password' || hints.indexOf('password') >= 0 || hints.indexOf('passwd') >= 0 || hints.indexOf('loginpp') >= 0)) {
                                if (vis) {
                                    bestPw = el;
                                    bestRoot = root;
                                }
                            }
                        }
                    }

                    if (!bestPw) {
                        for (var r2 = 0; r2 < roots.length; r2++) {
                            try {
                                var p = roots[r2].querySelector('$LOGIN_PW_SELECTOR');
                                if (p && !p.disabled) {
                                    bestPw = p;
                                    bestRoot = roots[r2];
                                    break;
                                }
                            } catch (e) {}
                        }
                    }

                    if (!bestPw && visInputs.length >= 2) {
                        bestUser = visInputs[0].el;
                        bestPw = visInputs[1].el;
                        bestRoot = visInputs[1].root;
                    }

                    if (bestPw && !bestUser) {
                        for (var u = 0; u < visInputs.length; u++) {
                            var item = visInputs[u];
                            if (item.el === bestPw || item.type === 'password') continue;
                            if (item.hints.indexOf('user') >= 0 || item.hints.indexOf('name') >= 0 || item.hints.indexOf('login') >= 0 || item.hints.indexOf('account') >= 0 || item.hints.indexOf('email') >= 0) {
                                bestUser = item.el;
                                break;
                            }
                        }
                        if (!bestUser) {
                            for (var u2 = 0; u2 < visInputs.length; u2++) {
                                if (visInputs[u2].el !== bestPw && visInputs[u2].type !== 'password') {
                                    bestUser = visInputs[u2].el;
                                    break;
                                }
                            }
                        }
                    }

                    return { root: bestRoot, user: bestUser, pw: bestPw, totalInputs: totalInputs, pwCount: pwCount, visCount: visInputs.length };
                }

                function findLoginButton(roots, primaryRoot) {
                    var ordered = primaryRoot ? [primaryRoot].concat(roots.filter(function(x) { return x !== primaryRoot; })) : roots;
                    var exactLabels = ['login', 'log in', 'sign in', 'دخول', 'تسجيل الدخول'];
                    var best = null;
                    var bestScore = -1;

                    for (var r = 0; r < ordered.length; r++) {
                        var root = ordered[r];
                        try {
                            var known = root.querySelector('#loginbutton, #LoginId, #login_btn, #loginbtn, #pc-login-btn, #btnLogin, button[type="submit"], input[type="submit"]');
                            if (known && isVisible(known)) return known;
                        } catch (e) {}

                        var nodes = [];
                        try {
                            nodes = root.querySelectorAll('button, input[type="submit"], input[type="button"], a, [role="button"], md-button, span, div');
                        } catch (e) { continue; }

                        for (var i = 0; i < nodes.length; i++) {
                            var el = nodes[i];
                            if (!isVisible(el)) continue;
                            var tag = (el.tagName || '').toLowerCase();
                            var text = ((el.innerText || el.textContent || el.value || '') + '').trim().toLowerCase();
                            var isExact = exactLabels.indexOf(text) >= 0;
                            var attr = ((el.id || '') + ' ' + (el.name || '') + ' ' + (el.className || '') + ' ' + (el.getAttribute('ng-click') || '')).toLowerCase();
                            var isLoginAttr = attr.indexOf('loginbtn') >= 0 || attr.indexOf('login_btn') >= 0 || attr.indexOf('login-btn') >= 0 || attr.indexOf('login()') >= 0 || attr.indexOf('submitlogin') >= 0 || attr.indexOf('dologin') >= 0;
                            if (!isExact && !isLoginAttr) continue;
                            if ((tag === 'div' || tag === 'span') && el.children && el.children.length > 1) continue;
                            var score = 0;
                            if (isExact) score += 6;
                            if (isLoginAttr) score += 4;
                            if (tag === 'button' || tag === 'input' || tag === 'md-button') score += 4;
                            else if (tag === 'a') score += 2;
                            if (score > bestScore) {
                                bestScore = score;
                                best = el;
                            }
                        }
                    }
                    return best;
                }

                if (!PASS) return 'NO_PASS';
                var roots = collectRoots();
                var found = findFields(roots);
                if (!found.pw || !found.root) {
                    return 'NO_FORM:r=' + roots.length + ',i=' + found.totalInputs + ',v=' + found.visCount + ',p=' + found.pwCount;
                }

                var bodyText = ((found.root.body && found.root.body.innerText) || (document.body && document.body.innerText) || '').toLowerCase();
                if (bodyText.indexOf('retry after') >= 0 || bodyText.indexOf('invalid currently') >= 0) {
                    // Never keep spamming login while router lockout timer is active!
                    return 'LOCKED';
                }
                if (!FORCE && (bodyText.indexOf('duplicated login') >= 0 || bodyText.indexOf('duplicate login') >= 0)) {
                    return 'DUPLICATED';
                }
                if (!FORCE && document.__ncAutoLoginSubmitted) {
                    return 'ALREADY_TRIED';
                }

                document.__ncAutoLoginSubmitted = true;
                if (found.user && USER) {
                    setNativeValue(found.user, USER);
                }

                var pwType = (found.pw.getAttribute('type') || found.pw.type || '').toLowerCase();
                var userLen = found.user ? (found.user.value || '').length : 0;

                // Custom JS *-masked text password field (e.g. WE Egypt Zyxel VMG3625-T50B V550):
                // Bulk value assignment breaks the router's internal keystroke buffer and produces only "*".
                // Focus + clear it, then let Android dispatch real keystrokes character-by-character!
                if (pwType !== 'password') {
                    window.__ncTargetPw = found.pw;
                    window.__ncTargetRoot = found.root;
                    window.__ncTargetRoots = roots;
                    try { found.pw.focus(); } catch (e) {}
                    try { found.pw.click(); } catch (e) {}
                    var oldLen = (found.pw.value || '').length;
                    try { if (typeof found.pw.select === 'function') found.pw.select(); } catch (e) {}
                    try {
                        var proto = (found.pw.ownerDocument && found.pw.ownerDocument.defaultView && found.pw.ownerDocument.defaultView.HTMLInputElement)
                            ? found.pw.ownerDocument.defaultView.HTMLInputElement.prototype
                            : window.HTMLInputElement.prototype;
                        var setter = Object.getOwnPropertyDescriptor(proto, 'value');
                        if (setter && setter.set) setter.set.call(found.pw, '');
                        else found.pw.value = '';
                    } catch (e) { found.pw.value = ''; }
                    try { found.pw.dispatchEvent(new Event('input', { bubbles: true })); } catch (e) {}
                    return 'TYPE_PW_NATIVE:t=' + pwType + ',u=' + userLen + ',old=' + oldLen;
                }

                setNativeValue(found.pw, PASS);
                var pwLen = (found.pw.value || '').length;

                // Standard <input type="password">: single clean click after framework digest settles
                setTimeout(function() {
                    try {
                        var liveBody = ((found.root.body && found.root.body.innerText) || (document.body && document.body.innerText) || '').toLowerCase();
                        if (liveBody.indexOf('retry after') >= 0 || liveBody.indexOf('invalid currently') >= 0) return;

                        var btn = findLoginButton(roots, found.root);
                        if (btn) {
                            try { btn.disabled = false; btn.removeAttribute('disabled'); btn.removeAttribute('aria-disabled'); } catch (e) {}
                            if (typeof btn.click === 'function') {
                                btn.click();
                            } else {
                                btn.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
                            }
                        } else if (found.pw.form) {
                            if (typeof found.pw.form.requestSubmit === 'function') {
                                found.pw.form.requestSubmit();
                            } else {
                                found.pw.form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
                            }
                        } else {
                            found.pw.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                        }
                    } catch (e) {}
                }, 400);

                return 'SUBMITTED:t=' + pwType + ',u=' + userLen + ',p=' + pwLen + '/' + PASS.length;
            } catch (err) {
                return 'ERR:' + (err && err.message ? err.message : String(err));
            }
        })();
    """.trimIndent()
}

private fun buildClickLoginAfterTypingScript(expectedPwLen: Int): String {
    return """
        (function() {
            try {
                var pw = window.__ncTargetPw;
                var root = window.__ncTargetRoot || document;
                var roots = window.__ncTargetRoots || [document];
                if (!pw) return 'ERR:no_pw_ref';
                var liveBody = ((root.body && root.body.innerText) || (document.body && document.body.innerText) || '').toLowerCase();
                if (liveBody.indexOf('retry after') >= 0 || liveBody.indexOf('invalid currently') >= 0) {
                    return 'LOCKED';
                }
                var typedLen = (pw.value || '').length;

                var exactLabels = ['login', 'log in', 'sign in', 'دخول', 'تسجيل الدخول'];
                var best = null;
                var bestScore = -1;
                for (var r = 0; r < roots.length; r++) {
                    var rt = roots[r];
                    try {
                        var known = rt.querySelector('#loginbutton, #LoginId, #login_btn, #loginbtn, #pc-login-btn, #btnLogin, button[type="submit"], input[type="submit"]');
                        if (known && (known.offsetParent !== null || (known.getClientRects && known.getClientRects().length > 0))) {
                            best = known;
                            break;
                        }
                    } catch (e) {}
                    var nodes = [];
                    try {
                        nodes = rt.querySelectorAll('button, input[type="submit"], input[type="button"], a, [role="button"], md-button, span, div');
                    } catch (e) { continue; }
                    for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
                        if (el.offsetParent === null && (!el.getClientRects || el.getClientRects().length === 0)) continue;
                        var tag = (el.tagName || '').toLowerCase();
                        var text = ((el.innerText || el.textContent || el.value || '') + '').trim().toLowerCase();
                        var isExact = exactLabels.indexOf(text) >= 0;
                        var attr = ((el.id || '') + ' ' + (el.name || '') + ' ' + (el.className || '') + ' ' + (el.getAttribute('ng-click') || '')).toLowerCase();
                        var isLoginAttr = attr.indexOf('loginbtn') >= 0 || attr.indexOf('login_btn') >= 0 || attr.indexOf('login-btn') >= 0 || attr.indexOf('login()') >= 0 || attr.indexOf('submitlogin') >= 0 || attr.indexOf('dologin') >= 0;
                        if (!isExact && !isLoginAttr) continue;
                        if ((tag === 'div' || tag === 'span') && el.children && el.children.length > 1) continue;
                        var score = (isExact ? 6 : 0) + (isLoginAttr ? 4 : 0) + ((tag === 'button' || tag === 'input' || tag === 'md-button') ? 4 : (tag === 'a' ? 2 : 0));
                        if (score > bestScore) { bestScore = score; best = el; }
                    }
                }

                if (best) {
                    try { best.disabled = false; best.removeAttribute('disabled'); best.removeAttribute('aria-disabled'); } catch (e) {}
                    if (typeof best.click === 'function') best.click();
                    else best.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
                } else if (pw.form) {
                    if (typeof pw.form.requestSubmit === 'function') pw.form.requestSubmit();
                    else pw.form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
                } else {
                    pw.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                }
                return 'SUBMITTED:typed=' + typedLen + '/' + $expectedPwLen;
            } catch (e) {
                return 'ERR:' + (e && e.message ? e.message : String(e));
            }
        })();
    """.trimIndent()
}

private const val LOGIN_PW_SELECTOR =
    "input[type=\"password\"], #txt_Password, #Frm_Password, #loginpp, #pc-login-password, #userpassword, #password"

private fun buildCheckLoginFormVisibleScript(): String {
    return """
        (function() {
            try {
                var roots = [document];
                var hasUnreadableIframe = false;
                try {
                    var frames = document.querySelectorAll('iframe, frame');
                    for (var f = 0; f < frames.length; f++) {
                        try {
                            var fd = frames[f].contentDocument || (frames[f].contentWindow && frames[f].contentWindow.document);
                            if (fd) roots.push(fd);
                            else hasUnreadableIframe = true;
                        } catch (e) {
                            hasUnreadableIframe = true;
                        }
                    }
                } catch (e) {}

                var pwSelector = '$LOGIN_PW_SELECTOR';
                var logoutSelector = '#logout, .logout, [id*="logout" i], [class*="logout" i], [href*="logout" i], [onclick*="logout" i], #header_logout';
                var navSelector = '#menu, #mainMenu, #sideMenu, #leftMenu, #topMenu, #sidebar, .sidebar, #dashboard, #home_page';
                var errorHints = [
                    '504 gateway', 'gateway time-out', 'gateway timeout',
                    '502 bad gateway', 'bad gateway',
                    '503 service unavailable', 'service unavailable',
                    '500 internal server error', 'internal server error',
                    '404 not found', '403 forbidden',
                    'connection refused', 'unable to connect',
                    'this site can\'t be reached', 'err_connection'
                ];
                var isVis = function(el) {
                    return !!(el && (el.offsetParent !== null || (el.getClientRects && el.getClientRects().length > 0)));
                };

                var hasErrorPage = false;
                var hasExplicitLogout = false;
                var hasGenericNav = false;

                for (var r = 0; r < roots.length; r++) {
                    var rt = roots[r];
                    var pws = rt.querySelectorAll(pwSelector);
                    for (var i = 0; i < pws.length; i++) {
                        if (isVis(pws[i]) && !pws[i].disabled) {
                            return 'LOGIN_FORM';
                        }
                    }

                    // Match JS-masked text password fields (e.g. WE Egypt Zyxel VMG3625-T50B V550)
                    var textInputs = rt.querySelectorAll('input[type="text"], input:not([type])');
                    for (var t = 0; t < textInputs.length; t++) {
                        var ti = textInputs[t];
                        if (!isVis(ti) || ti.disabled) continue;
                        var hints = ((ti.id || '') + ' ' + (ti.name || '') + ' ' + (ti.placeholder || '') + ' ' + (ti.getAttribute('aria-label') || '') + ' ' + (ti.className || '')).toLowerCase();
                        if (hints.indexOf('pass') >= 0 || hints.indexOf('pwd') >= 0) {
                            return 'LOGIN_FORM';
                        }
                    }

                    var bodyLow = ((rt.body && rt.body.innerText) || '').toLowerCase();
                    if (bodyLow.indexOf('duplicated login') >= 0 || bodyLow.indexOf('duplicate login') >= 0) {
                        return 'DUPLICATED';
                    }
                    if (bodyLow.indexOf('user name') >= 0 && bodyLow.indexOf('password') >= 0 && rt.querySelectorAll('input').length <= 4) {
                        return 'LOGIN_FORM';
                    }

                    for (var e = 0; e < errorHints.length; e++) {
                        if (bodyLow.indexOf(errorHints[e]) >= 0) {
                            hasErrorPage = true;
                            break;
                        }
                    }

                    if (!hasExplicitLogout) {
                        try {
                            var loHits = rt.querySelectorAll(logoutSelector);
                            for (var l = 0; l < loHits.length; l++) {
                                if (isVis(loHits[l])) {
                                    hasExplicitLogout = true;
                                    break;
                                }
                            }
                        } catch (e2) {}
                    }
                    if (!hasExplicitLogout) {
                        if (bodyLow.indexOf('logout') >= 0 || bodyLow.indexOf('log out') >= 0 || bodyLow.indexOf('sign out') >= 0 || bodyLow.indexOf('تسجيل الخروج') >= 0) {
                            hasExplicitLogout = true;
                        }
                    }
                    if (!hasGenericNav && !hasUnreadableIframe) {
                        try {
                            var navHits = rt.querySelectorAll(navSelector);
                            for (var n = 0; n < navHits.length; n++) {
                                if (isVis(navHits[n])) {
                                    hasGenericNav = true;
                                    break;
                                }
                            }
                        } catch (e3) {}
                    }
                }

                // Prefer positive logged-in signal before errorHints so router logs mentioning "Connection refused" aren't misread as error pages.
                // When a cross-origin/unreadable iframe exists, require an explicit logout signal rather than generic nav elements.
                var hasPositiveLogin = hasExplicitLogout || (!hasUnreadableIframe && hasGenericNav);
                if (hasPositiveLogin) return 'LOGGED_IN';
                if (hasErrorPage) return 'ERROR_PAGE';
                var topText = ((document.body && document.body.innerText) || '').trim();
                if (topText.length < 10) return 'LOADING';
                return 'LOADING';
            } catch (e) {
                return 'LOADING';
            }
        })();
    """.trimIndent()
}

private fun buildRouterAutoLogoutScript(): String {
    return """
        (function() {
            try {
                // Skip if still on login page
                var loginInputs = document.querySelectorAll('$LOGIN_PW_SELECTOR');
                for (var li = 0; li < loginInputs.length; li++) {
                    var el = loginInputs[li];
                    if (el.offsetParent !== null || (el.getClientRects && el.getClientRects().length > 0)) {
                        return 'NOT_LOGGED_IN';
                    }
                }
                var bodyLow = ((document.body && document.body.innerText) || '').toLowerCase();
                if (bodyLow.indexOf('user name') >= 0 && bodyLow.indexOf('password') >= 0 && document.querySelectorAll('input').length <= 3) {
                    return 'NOT_LOGGED_IN';
                }

                // Auto-confirm any browser confirm() logout prompt
                try { window.confirm = function() { return true; }; } catch (e) {}

                var roots = [document];
                try {
                    var frames = document.querySelectorAll('iframe, frame');
                    for (var f = 0; f < frames.length; f++) {
                        try {
                            var fd = frames[f].contentDocument || (frames[f].contentWindow && frames[f].contentWindow.document);
                            if (fd) roots.push(fd);
                        } catch (e) {}
                    }
                } catch (e) {}

                var clicked = false;
                var exact = ['logout', 'log out', 'sign out', 'تسجيل الخروج', 'خروج'];
                for (var r = 0; r < roots.length && !clicked; r++) {
                    var rt = roots[r];
                    try {
                        var known = rt.querySelector('#logout, #logoutBtn, #logout_btn, #btnLogout, [ng-click*="logout" i], [onclick*="logout" i], a[href*="logout" i]');
                        if (known) {
                            try { known.click(); clicked = true; break; } catch (e) {}
                        }
                    } catch (e) {}
                    var nodes = [];
                    try { nodes = rt.querySelectorAll('button, a, li, span, div, [role="button"]'); } catch (e) { continue; }
                    for (var i = 0; i < nodes.length; i++) {
                        var n = nodes[i];
                        var tag = (n.tagName || '').toLowerCase();
                        if ((tag === 'div' || tag === 'span' || tag === 'li') && n.children && n.children.length > 1) continue;
                        var txt = ((n.innerText || n.textContent || n.title || n.getAttribute('aria-label') || '') + '').trim().toLowerCase();
                        if (exact.indexOf(txt) >= 0) {
                            try { n.click(); clicked = true; break; } catch (e) {}
                        }
                    }
                }

                // If a confirmation dialog pops up (Zyxel OPAL), confirm it
                if (clicked) {
                    setTimeout(function() {
                        try {
                            var btns = document.querySelectorAll('button, input[type="button"], a');
                            for (var b = 0; b < btns.length; b++) {
                                var bt = ((btns[b].innerText || btns[b].value || '') + '').trim().toLowerCase();
                                if (bt === 'ok' || bt === 'yes' || bt === 'confirm' || bt === 'تأكيد' || bt === 'موافق') {
                                    btns[b].click();
                                    break;
                                }
                            }
                        } catch (e) {}
                    }, 180);
                }

                // Always also fire same-origin logout API fallback (covers collapsed menus)
                var sk = '';
                try { sk = sessionStorage.getItem('sessionkey') || localStorage.getItem('sessionkey') || window.sessionkey || ''; } catch (e) {}
                var hdrs = { 'X-Requested-With': 'XMLHttpRequest' };
                if (sk) hdrs['CSRFToken'] = sk;
                var q = sk ? ('?sessionkey=' + encodeURIComponent(sk)) : '';
                try { fetch('/cgi-bin/UserLogout' + q, { method: 'POST', credentials: 'same-origin', headers: hdrs }).catch(function(){}); } catch (e) {}
                try { fetch('/UserLogout' + q, { method: 'POST', credentials: 'same-origin', headers: hdrs }).catch(function(){}); } catch (e) {}
                try { fetch('/cgi-bin/UserLogout' + q, { method: 'GET', credentials: 'same-origin', headers: hdrs }).catch(function(){}); } catch (e) {}

                return clicked ? 'LOGOUT_CLICKED' : 'LOGOUT_API';
            } catch (e) {
                return 'ERR:' + (e && e.message ? e.message : String(e));
            }
        })();
    """.trimIndent()
}

private fun fireWebCookieLogout(
    baseUrl: String,
    cookieHeader: String,
    hostOnly: String,
    allowRemoteSelfSigned: Boolean
) {
    if (cookieHeader.isBlank() || baseUrl.isBlank()) return
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
        runCatching {
            val client = LocalNetworkClient.buildLanClient(
                targetHost = hostOnly,
                initialCookieHeader = cookieHeader,
                allowSelfSigned = allowRemoteSelfSigned,
                allowCleartext = LocalNetworkClient.isPrivateLanHost(hostOnly)
            )
            val emptyBody = okhttp3.RequestBody.create(null, ByteArray(0))
            for (path in listOf("/cgi-bin/UserLogout", "/UserLogout")) {
                runCatching {
                    val req = okhttp3.Request.Builder()
                        .url("$baseUrl$path")
                        .post(emptyBody)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Referer", "$baseUrl/")
                        .header("Origin", baseUrl)
                        .build()
                    client.newCall(req).execute().close()
                }
            }
            runCatching {
                val req = okhttp3.Request.Builder()
                    .url("$baseUrl/cgi-bin/UserLogout")
                    .get()
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Referer", "$baseUrl/")
                    .build()
                client.newCall(req).execute().close()
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RouterWebScreen(
    state: AppUiState,
    guideText: String? = null,
    autoOpenEmbedded: Boolean = false,
    onReleaseSession: (onDone: () -> Unit) -> Unit = { it() },
    onRenewSession: suspend () -> Boolean = { false },
    onLoadVaultCredentials: suspend (String) -> Pair<String, String>? = { null },
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = state.activeRouter
    val isRemote = profile?.isUsingRemote() == true
    val host = profile?.activeHost().orEmpty()
    val hostOnly = LocalNetworkClient.extractHostname(host)
    val allowRemoteSelfSigned = isRemote && profile?.trustSelfSignedRemote == true
    val url = if (host.isNotBlank()) "${if (profile?.useHttps != false) "https" else "http"}://$host" else ""
    val savedUser = profile?.username ?: "admin"

    val store = remember(context) { com.personal.netcontrol.data.storage.SecureStore(context.applicationContext) }
    val sessionEpoch by com.personal.netcontrol.data.storage.SecureStore.sessionEpoch.collectAsState()
    val sharedSessionKey = remember(profile?.id, host) {
        if (profile != null && profile.id.isNotBlank() && host.isNotBlank()) "${profile.id}|$host" else ""
    }
    var sharedSession by remember(sharedSessionKey) {
        mutableStateOf<com.personal.netcontrol.data.storage.SecureStore.SavedZyxelSession?>(null)
    }
    var sessionLoaded by remember(sharedSessionKey) { mutableStateOf(sharedSessionKey.isBlank()) }

    LaunchedEffect(sharedSessionKey, sessionEpoch, state.isConnected) {
        if (sharedSessionKey.isBlank()) {
            sharedSession = null
            sessionLoaded = true
            return@LaunchedEffect
        }
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { store.loadZyxelSession(sharedSessionKey) }.getOrNull()
        }
        sharedSession = loaded
        sessionLoaded = true
    }

    val hasSharedCookie = sharedSession?.cookieHeader?.isNotBlank() == true

    var useEmbeddedCompat by remember(autoOpenEmbedded) { mutableStateOf(autoOpenEmbedded) }
    var isReleasingSession by remember { mutableStateOf(false) }
    var isLoggingOutWeb by remember { mutableStateOf(false) }
    var autoLogoutTriggered by remember { mutableStateOf(false) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }
    var copiedLabel by remember { mutableStateOf<String?>(null) }

    fun copySecretToClipboard(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, value).apply {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                description.extras = android.os.PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
            }
        }
        cm.setPrimaryClip(clip)
    }

    // Back / topbar exit: preserve the active shared app session instead of killing it
    fun exitEmbeddedPreservingShared(then: () -> Unit) {
        if (isLoggingOutWeb) return
        if (hasSharedCookie) {
            autoLogoutTriggered = true
            then()
            return
        }
        val wv = activeWebView
        if (!useEmbeddedCompat || wv == null) {
            then()
            return
        }
        isLoggingOutWeb = true
        autoLogoutTriggered = true
        val cookieHeader = runCatching { android.webkit.CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
        scope.launch {
            val jsRes = runCatching {
                kotlinx.coroutines.suspendCancellableCoroutine<String> { cont ->
                    wv.evaluateJavascript(buildRouterAutoLogoutScript()) { raw ->
                        if (cont.isActive) cont.resume(raw.orEmpty().trim('"'))
                    }
                }
            }.getOrDefault("ERR")

            if (jsRes != "NOT_LOGGED_IN" && url.isNotBlank()) {
                fireWebCookieLogout(url, cookieHeader, hostOnly, allowRemoteSelfSigned)
                kotlinx.coroutines.delay(700)
            }
            runCatching {
                val cm = android.webkit.CookieManager.getInstance()
                cm.removeAllCookies(null)
                cm.flush()
            }
            isLoggingOutWeb = false
            then()
        }
    }

    // Explicit logout / release button: ALWAYS logs out and clears vault session
    fun performExplicitLogoutAndRelease(then: () -> Unit) {
        if (isLoggingOutWeb) return
        isLoggingOutWeb = true
        autoLogoutTriggered = true
        val wv = activeWebView
        val cookieHeader = if (url.isNotBlank()) {
            runCatching { android.webkit.CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
        } else ""
        scope.launch {
            if (wv != null) {
                val jsRes = runCatching {
                    kotlinx.coroutines.suspendCancellableCoroutine<String> { cont ->
                        wv.evaluateJavascript(buildRouterAutoLogoutScript()) { raw ->
                            if (cont.isActive) cont.resume(raw.orEmpty().trim('"'))
                        }
                    }
                }.getOrDefault("ERR")
                if (jsRes != "NOT_LOGGED_IN" && url.isNotBlank()) {
                    fireWebCookieLogout(url, cookieHeader, hostOnly, allowRemoteSelfSigned)
                    kotlinx.coroutines.delay(600)
                }
            }
            runCatching {
                val cm = android.webkit.CookieManager.getInstance()
                cm.removeAllCookies(null)
                cm.flush()
            }
            onReleaseSession {
                sharedSession = null
                isLoggingOutWeb = false
                then()
            }
        }
    }

    androidx.activity.compose.BackHandler(enabled = useEmbeddedCompat) {
        exitEmbeddedPreservingShared { useEmbeddedCompat = false }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        ScreenTopBar(
            title = if (isRemote) "صفحة الراوتر (عن بُعد)" else "صفحة الراوتر الذكية",
            onBack = {
                if (useEmbeddedCompat) exitEmbeddedPreservingShared { useEmbeddedCompat = false } else onBack()
            },
            actions = {
                if (useEmbeddedCompat) {
                    TextButton(
                        enabled = !isLoggingOutWeb,
                        onClick = { exitEmbeddedPreservingShared { useEmbeddedCompat = false } }
                    ) {
                        Text(
                            if (isLoggingOutWeb) "جارٍ الخروج..." else "الرجوع",
                            color = if (isLoggingOutWeb) NcColors.WarningAmber else NcColors.SkyBlue,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        )

        if (!useEmbeddedCompat) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    GlassCard(cornerRadius = 24.dp, contentPadding = 18.dp) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                VendorLogoAvatar(
                                    brand = profile?.modelType?.brand ?: "Zyxel",
                                    isDemo = profile?.modelType == com.personal.netcontrol.data.model.RouterModelType.DEMO,
                                    size = 50.dp,
                                    cornerRadius = 15.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isRemote) "الاتصال عن بُعد" else "الاتصال المحلي",
                                        color = nc.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                    Text(
                                        text = url,
                                        color = NcColors.CyanGlow,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Text(
                                text = "يدعم التطبيق الآن تحرير جلسة الراوتر ثم الدخول التلقائي مباشرة باسم المستخدم وكلمة المرور المحفوظة بدون كتابتها يدوياً.",
                                color = nc.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                // Primary: One-tap Auto-Login / shared session inside compatibility WebView
                item { SectionTitle("1) دخول تلقائي مباشر داخل التطبيق") }
                item {
                    GradientButton(
                        text = when {
                            profile == null || url.isBlank() -> "لا يوجد راوتر نشط متصل حالياً"
                            isReleasingSession -> "جارٍ تحرير الجلسة..."
                            profile.modelType.isFullZyxelApi && hasSharedCookie -> "فتح صفحة الراوتر بجلسة التطبيق"
                            else -> "فتح ودخول تلقائي (بدون كتابة البيانات)"
                        },
                        icon = Icons.Rounded.AutoAwesome,
                        loading = isReleasingSession,
                        onClick = {
                            if (profile == null || url.isBlank() || isReleasingSession) return@GradientButton
                            if (profile.modelType.isFullZyxelApi && hasSharedCookie) {
                                useEmbeddedCompat = true
                            } else {
                                isReleasingSession = true
                                onReleaseSession {
                                    isReleasingSession = false
                                    useEmbeddedCompat = true
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Secondary: External Chrome + copy tools
                item { SectionTitle("2) أو الفتح في متصفح Chrome") }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            enabled = profile != null && url.isNotBlank() && !isReleasingSession && !isLoggingOutWeb,
                            onClick = {
                                if (!isReleasingSession && !isLoggingOutWeb && url.isNotBlank()) {
                                    isReleasingSession = true
                                    performExplicitLogoutAndRelease {
                                        isReleasingSession = false
                                        copiedLabel = "تم تحرير الجلسة — يمكنك الدخول في المتصفح"
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }.onFailure {
                                            copiedLabel = "تعذر فتح المتصفح تلقائياً"
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, null, modifier = Modifier.size(18.dp), tint = NcColors.SkyBlue)
                            Spacer(Modifier.width(8.dp))
                            Text("تحرير الجلسة وفتح في Chrome", fontSize = 13.sp, color = nc.textPrimary, fontWeight = FontWeight.SemiBold)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("user", savedUser))
                                    copiedLabel = "تم نسخ اسم المستخدم"
                                },
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Person, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("نسخ المستخدم", fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                enabled = profile != null,
                                onClick = {
                                    val routerId = profile?.id ?: return@OutlinedButton
                                    scope.launch {
                                        val creds = onLoadVaultCredentials(routerId)
                                        if (!creds?.second.isNullOrBlank()) {
                                            copySecretToClipboard("pass", creds!!.second)
                                            copiedLabel = "تم نسخ كلمة المرور"
                                        } else {
                                            copiedLabel = "لا توجد كلمة مرور محفوظة في الخزنة لهذا الراوتر"
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Key, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("نسخ الباسورد", fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }

                copiedLabel?.let { note ->
                    item {
                        Text(
                            text = "✓ $note",
                            color = NcColors.SuccessGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }

                item {
                    GlassCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                        Text(
                            text = "ملاحظة: الدخول التلقائي يعمل فقط مع عنوان الراوتر المحفوظ لديك، ولا يُرسل بياناتك لأي موقع خارجي. في Chrome قد تظهر رسالة «اتصال غير آمن» بسبب الشهادة الذاتية — اضغط Advanced ثم Proceed.",
                            color = nc.textSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        } else if (profile == null || url.isBlank()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassCard(cornerRadius = 20.dp, contentPadding = 20.dp) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconBadge(Icons.Rounded.WifiOff, NcColors.WarningAmber)
                        Text(
                            "لا يوجد راوتر نشط متصل حالياً — اتصل بالراوتر من الشاشة الرئيسية أولاً.",
                            color = nc.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        } else {
            // Safe software-rendered WebView with origin-scoped auto-login & verified shared session
            var loadProgress by remember { mutableIntStateOf(0) }
            var errorMsg by remember { mutableStateOf<String?>(null) }
            var webViewRef by remember { mutableStateOf<WebView?>(null) }
            var autoLoginStatus by remember { mutableStateOf<String?>("جارٍ تجهيز جلسة الراوتر...") }
            var attemptTrigger by remember { mutableIntStateOf(1) }
            var forceNextAttempt by remember { mutableStateOf(false) }
            var autoLoginPausedAfterLogout by remember { mutableStateOf(false) }
            var recoveryUsed by remember(sharedSessionKey) { mutableStateOf(false) }
            var initialUrlLoaded by remember(sharedSessionKey, url) { mutableStateOf(false) }

            fun injectCookiesIntoManager(cookieHeader: String, clearFirst: Boolean = false) {
                if (url.isBlank() || cookieHeader.isBlank()) return
                runCatching {
                    val cm = android.webkit.CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    if (clearFirst) {
                        cm.removeAllCookies(null)
                    }
                    cookieHeader.split(";")
                        .map { it.trim() }
                        .filter { it.contains("=") }
                        .forEach { cookie ->
                            cm.setCookie(url, "$cookie; Path=/")
                        }
                    cm.flush()
                }
            }

            // Inject cookies off-main-thread load before the very first loadUrl(url)
            LaunchedEffect(webViewRef, sessionLoaded, url) {
                val wv = webViewRef ?: return@LaunchedEffect
                if (!sessionLoaded || initialUrlLoaded || url.isBlank()) return@LaunchedEffect
                val ck = sharedSession?.cookieHeader.orEmpty()
                if (ck.isNotBlank()) {
                    injectCookiesIntoManager(ck, clearFirst = false)
                }
                initialUrlLoaded = true
                autoLoginStatus = if (ck.isNotBlank()) {
                    "جارٍ التحقق من جلسة التطبيق النشطة..."
                } else {
                    "جارٍ تحميل صفحة الراوتر..."
                }
                wv.loadUrl(url)
            }

            // Sync refreshed cookies if driver updates SecureStore while WebView stays open
            LaunchedEffect(sharedSession?.cookieHeader, sessionEpoch) {
                if (!initialUrlLoaded) return@LaunchedEffect
                val ck = sharedSession?.cookieHeader.orEmpty()
                if (ck.isNotBlank()) {
                    injectCookiesIntoManager(ck, clearFirst = false)
                }
            }

            fun isPrivateLanHostFast(h: String): Boolean {
                val c = h.trim().lowercase()
                if (c.isEmpty()) return false
                if (c == "localhost" || c.startsWith("127.") || c.startsWith("192.168.") || c.startsWith("10.")) return true
                return Regex("^172\\.(1[6-9]|2[0-9]|3[0-1])\\.").containsMatchIn(c)
            }

            fun isAllowedHost(targetUrl: String?): Boolean {
                val targetHost = runCatching { Uri.parse(targetUrl.orEmpty()).host.orEmpty() }.getOrDefault("")
                if (targetHost.isBlank()) return false
                return targetHost.equals(hostOnly, ignoreCase = true) || isPrivateLanHostFast(targetHost)
            }

            LaunchedEffect(attemptTrigger, webViewRef, sessionLoaded, initialUrlLoaded) {
                val wv = webViewRef ?: return@LaunchedEffect
                if (!sessionLoaded || !initialUrlLoaded) return@LaunchedEffect
                val force = forceNextAttempt
                forceNextAttempt = false
                if (autoLoginPausedAfterLogout && !force) {
                    return@LaunchedEffect
                }
                autoLoginPausedAfterLogout = false

                // Shared session path for Zyxel API routers: verify after load & renew once if expired (no password injected)
                if (profile.modelType.isFullZyxelApi && !force) {
                    val checkJs = buildCheckLoginFormVisibleScript()
                    var detectedState = "LOADING"
                    val maxCheckTicks = if (isRemote) 18 else 14
                    for (tick in 0 until maxCheckTicks) {
                        val currentUrl = wv.url
                        if (isAllowedHost(currentUrl)) {
                            val checkRes = kotlinx.coroutines.suspendCancellableCoroutine<String> { cont ->
                                wv.evaluateJavascript(checkJs) { raw ->
                                    if (cont.isActive) cont.resume(raw.orEmpty().trim('"'))
                                }
                            }
                            if (checkRes == "LOGGED_IN" || checkRes == "LOGIN_FORM" || checkRes == "DUPLICATED" || checkRes == "ERROR_PAGE") {
                                detectedState = checkRes
                                break
                            }
                        }
                        kotlinx.coroutines.delay(450)
                    }
                    when (detectedState) {
                        "LOGGED_IN" -> {
                            autoLoginStatus = if (hasSharedCookie) {
                                "تم فتح صفحة الراوتر بجلسة التطبيق النشطة ✓"
                            } else {
                                "صفحة الراوتر جاهزة ✓"
                            }
                            return@LaunchedEffect
                        }
                        "ERROR_PAGE" -> {
                            autoLoginStatus = "عرض الراوتر صفحة خطأ مؤقتة (504/500/تعذر التحميل) — اضغط تحديث للمحاولة مجدداً."
                            return@LaunchedEffect
                        }
                        "DUPLICATED" -> {
                            autoLoginStatus = "الجلسة ما زالت مشغولة (Duplicated login) — اضغط تحديث أو دخول تلقائي بعد ثوانٍ"
                            return@LaunchedEffect
                        }
                        "LOGIN_FORM" -> {
                            if (!recoveryUsed) {
                                recoveryUsed = true
                                autoLoginStatus = "انتهت الجلسة المحفوظة — جارٍ تجديد الدخول من الخزنة..."
                                val renewed = onRenewSession()
                                if (renewed) {
                                    val fresh = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        runCatching { store.loadZyxelSession(sharedSessionKey) }.getOrNull()
                                    }
                                    if (fresh != null && fresh.cookieHeader.isNotBlank()) {
                                        sharedSession = fresh
                                        injectCookiesIntoManager(fresh.cookieHeader, clearFirst = true)
                                        autoLoginStatus = "تم تجديد الجلسة — جارٍ إعادة تحميل صفحة الراوتر..."
                                        wv.loadUrl(url)
                                        return@LaunchedEffect
                                    }
                                }
                                autoLoginStatus = "تعذر تجديد الجلسة تلقائياً — اضغط «دخول تلقائي» أو أعد الاتصال من التطبيق."
                            } else {
                                autoLoginStatus = "ظهرت صفحة الدخول بعد تجديد الجلسة — اضغط «دخول تلقائي» للمتابعة."
                            }
                            return@LaunchedEffect
                        }
                        else -> {
                            autoLoginStatus = "تم تحميل الصفحة — تحقق من حالتها أو اضغط تحديث."
                            return@LaunchedEffect
                        }
                    }
                }

                // Fallback auto-login (non-Zyxel router or explicit user tap on "دخول تلقائي")
                val creds = onLoadVaultCredentials(profile.id)
                if (creds == null || creds.second.isBlank()) {
                    autoLoginStatus = "الدخول التلقائي غير متاح — لا توجد كلمة مرور محفوظة في الخزنة لهذا الراوتر."
                    return@LaunchedEffect
                }
                val vaultUser = creds.first
                val vaultPass = creds.second
                var lastDiag = ""
                var postLoadAttempts = 0
                val maxTotalTicks = if (isRemote) 120 else 60 // up to 60s remote / 30s local
                val maxPostLoadAttempts = if (isRemote) 30 else 24
                for (tick in 0 until maxTotalTicks) {
                    val currentUrl = wv.url
                    if (isAllowedHost(currentUrl)) {
                        if (loadProgress < 100 && tick > 2) {
                            autoLoginStatus = if (isRemote) {
                                "جارٍ تحميل صفحة الراوتر عن بُعد... ($loadProgress%)"
                            } else {
                                "جارٍ تحميل صفحة الراوتر... ($loadProgress%)"
                            }
                        }
                        val js = buildRouterAutoLoginScript(vaultUser, vaultPass, force = force)
                        val result = kotlinx.coroutines.suspendCancellableCoroutine<String> { cont ->
                            wv.evaluateJavascript(js) { raw ->
                                if (cont.isActive) cont.resume(raw.orEmpty().trim('"'))
                            }
                        }
                        when {
                            result.startsWith("TYPE_PW_NATIVE") -> {
                                autoLoginStatus = "جارٍ كتابة كلمة المرور بأمان..."
                                wv.requestFocus()
                                kotlinx.coroutines.delay(90)
                                val oldLen = Regex("old=(\\d+)").find(result)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                                repeat((oldLen + 2).coerceAtMost(24)) {
                                    wv.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DEL))
                                    wv.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_DEL))
                                    kotlinx.coroutines.delay(8)
                                }
                                val kcm = android.view.KeyCharacterMap.load(android.view.KeyCharacterMap.VIRTUAL_KEYBOARD)
                                for (ch in vaultPass) {
                                    val events = kcm.getEvents(charArrayOf(ch))
                                    if (events != null && events.isNotEmpty()) {
                                        for (ev in events) {
                                            wv.dispatchKeyEvent(ev)
                                        }
                                    } else {
                                        val q = org.json.JSONObject.quote(ch.toString())
                                        wv.evaluateJavascript("try{document.execCommand('insertText',false,$q);}catch(e){}", null)
                                    }
                                    kotlinx.coroutines.delay(24)
                                }
                                kotlinx.coroutines.delay(220)
                                val clickJs = buildClickLoginAfterTypingScript(vaultPass.length)
                                val clickRes = kotlinx.coroutines.suspendCancellableCoroutine<String> { cont ->
                                    wv.evaluateJavascript(clickJs) { raw ->
                                        if (cont.isActive) cont.resume(raw.orEmpty().trim('"'))
                                    }
                                }
                                autoLoginStatus = when {
                                    clickRes == "LOCKED" -> "الراوتر موقّف الدخول مؤقتاً (انتظر انتهاء العداد الأحمر)"
                                    clickRes.startsWith("SUBMITTED") -> "تم إدخال البيانات والدخول تلقائياً ✓ (${clickRes.substringAfter(":", "")})"
                                    else -> "تعذر الضغط على Login ($clickRes)"
                                }
                                return@LaunchedEffect
                            }
                            result.startsWith("SUBMITTED") -> {
                                val detail = result.substringAfter(":", "")
                                autoLoginStatus = if (detail.isNotBlank()) {
                                    "تم إدخال البيانات والدخول تلقائياً ✓ ($detail)"
                                } else {
                                    "تم إدخال البيانات والدخول تلقائياً ✓"
                                }
                                return@LaunchedEffect
                            }
                            result == "LOCKED" -> {
                                autoLoginStatus = "الراوتر موقّف الدخول مؤقتاً (انتظر انتهاء العداد الأحمر ثم اضغط دخول تلقائي)"
                                return@LaunchedEffect
                            }
                            result == "DUPLICATED" -> {
                                autoLoginStatus = "الجلسة ما زالت مشغولة (Duplicated login) — اضغط تحديث أو دخول تلقائي بعد ثوانٍ"
                                return@LaunchedEffect
                            }
                            result == "ALREADY_TRIED" -> {
                                autoLoginStatus = null
                                return@LaunchedEffect
                            }
                            result == "NO_PASS" -> {
                                autoLoginStatus = "الدخول التلقائي بالمتصفح غير متاح هنا — أعد الاتصال بالراوتر من التطبيق لتجديد الجلسة."
                                return@LaunchedEffect
                            }
                            result.startsWith("ERR:") -> {
                                autoLoginStatus = "تعذر الحقن التلقائي ($result)"
                                return@LaunchedEffect
                            }
                            result.startsWith("NO_FORM") -> {
                                lastDiag = result
                                if (loadProgress >= 100) {
                                    postLoadAttempts++
                                    if (postLoadAttempts >= maxPostLoadAttempts) break
                                }
                            }
                            result == "null" || result.isBlank() -> {
                                lastDiag = "JS_NULL(url=${currentUrl.orEmpty().take(36)})"
                                if (loadProgress >= 100) {
                                    postLoadAttempts++
                                    if (postLoadAttempts >= maxPostLoadAttempts) break
                                }
                            }
                        }
                    } else if (tick > 4 && !currentUrl.isNullOrBlank()) {
                        lastDiag = "HOST_SKIP(${Uri.parse(currentUrl).host.orEmpty()})"
                    }
                    kotlinx.coroutines.delay(500)
                }
                autoLoginStatus = if (lastDiag.isNotBlank()) {
                    "لم تكتمل تعبئة البيانات تلقائياً ($lastDiag)"
                } else {
                    null
                }
            }

            if (!guideText.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = NcColors.CyanGlow.copy(alpha = 0.14f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, NcColors.CyanGlow.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AltRoute,
                            contentDescription = null,
                            tint = NcColors.CyanGlow,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "المسار الرسمي: $guideText",
                            color = nc.textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AssistChip(
                    onClick = {
                        autoLoginStatus = "جارٍ إعادة محاولة الدخول التلقائي..."
                        forceNextAttempt = true
                        attemptTrigger++
                    },
                    label = { Text("دخول تلقائي", fontSize = 11.sp, color = NcColors.CyanGlow) }
                )
                AssistChip(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("user", savedUser))
                        autoLoginStatus = "تم نسخ اسم المستخدم"
                    },
                    label = { Text("المستخدم", fontSize = 11.sp) }
                )
                AssistChip(
                    onClick = {
                        scope.launch {
                            val creds = onLoadVaultCredentials(profile.id)
                            if (!creds?.second.isNullOrBlank()) {
                                copySecretToClipboard("pass", creds!!.second)
                                autoLoginStatus = "تم نسخ كلمة المرور"
                            } else {
                                autoLoginStatus = "لا توجد كلمة مرور محفوظة في الخزنة لهذا الراوتر"
                            }
                        }
                    },
                    label = { Text("الباسورد", fontSize = 11.sp) }
                )
                AssistChip(
                    onClick = {
                        errorMsg = null
                        autoLoginPausedAfterLogout = false
                        recoveryUsed = false
                        autoLoginStatus = "جارٍ التحديث والتحقق من الجلسة..."
                        sharedSession?.cookieHeader?.takeIf { it.isNotBlank() }?.let { injectCookiesIntoManager(it, clearFirst = false) }
                        webViewRef?.loadUrl(url)
                        attemptTrigger++
                    },
                    label = { Text("تحديث", fontSize = 11.sp) }
                )
                AssistChip(
                    enabled = !isLoggingOutWeb,
                    onClick = {
                        autoLoginPausedAfterLogout = true
                        recoveryUsed = true
                        autoLoginStatus = "جارٍ تسجيل الخروج وتحرير الجلسة..."
                        performExplicitLogoutAndRelease {
                            autoLogoutTriggered = false
                            errorMsg = null
                            webViewRef?.loadUrl(url)
                            autoLoginStatus = "تم تسجيل الخروج وتحرير الجلسة ✓ (أعد الاتصال من التطبيق ثم افتح الصفحة)"
                        }
                    },
                    label = { Text("تسجيل خروج", fontSize = 11.sp, color = NcColors.DangerRose) }
                )
            }

            if (isLoggingOutWeb) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = NcColors.WarningAmber,
                    trackColor = nc.cardColor
                )
                Text(
                    text = "جارٍ تسجيل الخروج التلقائي لتحرير جلسة الراوتر...",
                    color = NcColors.WarningAmber,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                )
            } else autoLoginStatus?.let { msg ->
                Text(
                    text = msg,
                    color = when {
                        msg.contains("✓") -> NcColors.SuccessGreen
                        msg.startsWith("تعذر") || msg.startsWith("لم تكتمل") || msg.startsWith("الجلسة") -> NcColors.WarningAmber
                        else -> NcColors.SkyBlue
                    },
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                )
            }

            if (loadProgress in 1..99 && !isLoggingOutWeb) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = NcColors.ElectricBlue,
                    trackColor = nc.cardColor
                )
            }

            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            activeWebView = this
                            autoLogoutTriggered = false
                            // Software rendering avoids full-screen black surface glitches on some Android GPUs
                            setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
                            setBackgroundColor(android.graphics.Color.WHITE)
                            val cm = android.webkit.CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            @Suppress("DEPRECATION")
                            settings.savePassword = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            webChromeClient = object : android.webkit.WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: android.webkit.WebResourceRequest?
                                ): Boolean {
                                    val target = request?.url ?: return false
                                    val scheme = target.scheme.orEmpty().lowercase()
                                    val h = target.host.orEmpty()
                                    if (scheme == "http" && !LocalNetworkClient.isPrivateLanHost(h)) {
                                        errorMsg = "تم منع اتصال HTTP غير مشفر لعنوان عام ($h)"
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageStarted(view: WebView?, startedUrl: String?, favicon: android.graphics.Bitmap?) {
                                    super.onPageStarted(view, startedUrl, favicon)
                                    errorMsg = null
                                    if (loadProgress >= 100) loadProgress = 5
                                }

                                override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                    super.onPageFinished(view, finishedUrl)
                                    loadProgress = 100
                                    if (isAllowedHost(finishedUrl)) {
                                        attemptTrigger++
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: android.webkit.WebResourceRequest?,
                                    error: android.webkit.WebResourceError?
                                ) {
                                    super.onReceivedError(view, request, error)
                                    if (request?.isForMainFrame == true) {
                                        errorMsg = error?.description?.toString() ?: "تعذر تحميل صفحة الراوتر"
                                    }
                                }

                                @SuppressLint("WebViewClientOnReceivedSslError")
                                override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                                    val errHost = runCatching { Uri.parse(error?.url.orEmpty()).host.orEmpty() }.getOrDefault("")
                                    val allowedRemote = allowRemoteSelfSigned && errHost.equals(hostOnly, ignoreCase = true)
                                    if (LocalNetworkClient.isPrivateLanHost(errHost) || allowedRemote) {
                                        handler?.proceed()
                                    } else {
                                        handler?.cancel()
                                        errorMsg = "شهادة SSL مرفوضة ($errHost)"
                                    }
                                }
                            }
                        }
                    },
                    onRelease = { wv ->
                        if (!autoLogoutTriggered && !hasSharedCookie) {
                            autoLogoutTriggered = true
                            val ck = runCatching { android.webkit.CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
                            if (ck.isNotBlank()) {
                                fireWebCookieLogout(url, ck, hostOnly, allowRemoteSelfSigned)
                            }
                            runCatching {
                                val cm = android.webkit.CookieManager.getInstance()
                                cm.removeAllCookies(null)
                                cm.flush()
                            }
                        }
                        if (activeWebView === wv) activeWebView = null
                        wv.stopLoading()
                        wv.destroy()
                    }
                )

                if (loadProgress in 0..99 && errorMsg == null && !isLoggingOutWeb) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(nc.cardElevatedColor.copy(alpha = 0.96f)),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            color = NcColors.ElectricBlue,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = if (isRemote) "جارٍ فتح صفحة الراوتر عن بُعد..." else "جارٍ فتح صفحة الراوتر...",
                            color = nc.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (loadProgress > 0) "نسبة التحميل: $loadProgress%" else "جارٍ الاتصال عبر HTTPS...",
                            color = nc.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                errorMsg?.let { msg ->
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(NcColors.MidnightCard)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconBadge(Icons.Rounded.WifiOff, NcColors.DangerRose)
                        Text(msg, color = Color.White, fontSize = 13.sp)
                        Button(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }) { Text("فتح في Chrome") }
                    }
                }
            }
        }
    }
}
