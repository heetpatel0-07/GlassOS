package com.vk.glassos

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

object CCState {
    var open by mutableStateOf(false)
}

data class AppItem(
    val label: String,
    val pkg: String,
    val icon: ImageBitmap,
    val category: Int
)

fun loadApps(ctx: Context): List<AppItem> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .filter { it.activityInfo.packageName != ctx.packageName }
        .map {
            AppItem(
                it.loadLabel(pm).toString(),
                it.activityInfo.packageName,
                it.loadIcon(pm).toBitmap(160, 160).asImageBitmap(),
                it.activityInfo.applicationInfo.category
            )
        }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}

fun dockApps(ctx: Context, apps: List<AppItem>): List<AppItem> {
    val pm = ctx.packageManager
    val intents = listOf(
        Intent(Intent.ACTION_DIAL),
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
        Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
        Intent(MediaStore.ACTION_IMAGE_CAPTURE)
    )
    val picked = intents
        .mapNotNull { pm.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }
        .mapNotNull { p -> apps.find { it.pkg == p } }
        .distinctBy { it.pkg }
        .toMutableList()
    for (a in apps) {
        if (picked.size >= 4) break
        if (picked.none { it.pkg == a.pkg }) picked.add(a)
    }
    return picked.take(4)
}

fun isDefaultHome(ctx: Context): Boolean {
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val ri = ctx.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
    return ri?.activityInfo?.packageName == ctx.packageName
}

fun categoryName(c: Int): String = when (c) {
    0 -> "Games"
    1 -> "Music"
    2 -> "Entertainment"
    3 -> "Creativity"
    4 -> "Social"
    5 -> "News"
    6 -> "Travel"
    7 -> "Productivity"
    else -> "Utilities"
}

fun Modifier.glass(shape: Shape, tint: Float = 0.18f): Modifier = this
    .clip(shape)
    .background(
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = tint + 0.10f), Color.White.copy(alpha = tint - 0.06f))
        )
    )
    .border(
        1.dp,
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.7f),
                Color.White.copy(alpha = 0.08f),
                Color.White.copy(alpha = 0.3f)
            )
        ),
        shape
    )

class MainActivity : ComponentActivity() {
    private var refreshTick by mutableIntStateOf(0)
    private var homeSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        addOnNewIntentListener { homeSignal++ }
        setContent { GlassHome(refreshTick, homeSignal) }
    }

    override fun onResume() {
        super.onResume()
        refreshTick++
        try {
            if (Settings.canDrawOverlays(this)) {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, ControlCenterService::class.java)
                )
            }
        } catch (_: Exception) {
        }
    }
}

@Composable
fun jiggle(seed: Int): Float {
    val t = rememberInfiniteTransition(label = "jiggle")
    val a by t.animateFloat(
        initialValue = -1.8f,
        targetValue = 1.8f,
        animationSpec = infiniteRepeatable(
            tween(120 + (seed % 4) * 12, easing = LinearEasing),
            RepeatMode.Reverse
        ),
        label = "angle"
    )
    return a
}

@Composable
fun AppIcon(
    app: AppItem,
    editing: Boolean,
    size: Dp,
    showLabel: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit
) {
    val curOpen by rememberUpdatedState(onOpen)
    val curEdit by rememberUpdatedState(onEdit)
    val curRemove by rememberUpdatedState(onRemove)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (pressed) 0.86f else 1f,
        spring(dampingRatio = 0.45f, stiffness = 600f),
        label = "press"
    )
    val angle = if (editing) jiggle(app.label.length) else 0f
    val shape = RoundedCornerShape(percent = 24)

    Column(
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = angle
            }
            .pointerInput(editing) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { if (!editing) curOpen() },
                    onLongPress = { curEdit() }
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            Image(
                bitmap = app.icon,
                contentDescription = app.label,
                modifier = Modifier
                    .size(size)
                    .shadow(6.dp, shape)
                    .clip(shape)
            )
            if (editing && showLabel) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset((-4).dp, (-4).dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC888888))
                        .clickable { curRemove() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("–", color = Color.White, fontSize = 14.sp)
                }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            Text(
                app.label,
                style = TextStyle(
                    color = Color.White,
                    fontSize = 11.sp,
                    shadow = Shadow(Color.Black.copy(alpha = 0.5f), blurRadius = 6f)
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(68.dp)
            )
        }
    }
}

@Composable
fun SetupButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(top = 10.dp)
            .fillMaxWidth()
            .glass(RoundedCornerShape(18.dp), 0.28f)
            .clickable { onClick() }
            .padding(14.dp)
    ) {
        Text(text, color = Color.White, fontSize = 14.sp)
    }
}

@Composable
fun TodayPage(
    onSearch: () -> Unit,
    overlayOk: Boolean,
    homeOk: Boolean,
    onOverlay: () -> Unit,
    onHome: () -> Unit
) {
    val ctx = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var battery by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        while (true) {
            now = LocalDateTime.now()
            battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            delay(1000)
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(20.dp)
    ) {
        Spacer(Modifier.height(30.dp))
        Text(
            now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")),
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 18.sp
        )
        Text(
            now.format(DateTimeFormatter.ofPattern("h:mm")),
            color = Color.White,
            fontSize = 84.sp,
            fontWeight = FontWeight.Light
        )
        Spacer(Modifier.height(16.dp))
        if (!overlayOk || !homeOk) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(26.dp))
                    .padding(18.dp)
            ) {
                Text("Finish setup", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                if (!homeOk) SetupButton("Make Glass OS the default home", onHome)
                if (!overlayOk) SetupButton("Allow Control Center (display over apps)", onOverlay)
            }
            Spacer(Modifier.height(16.dp))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .glass(RoundedCornerShape(26.dp))
                .clickable { onSearch() }
                .padding(18.dp)
        ) {
            Text("Search apps", color = Color.White.copy(alpha = 0.9f), fontSize = 17.sp)
        }
        Spacer(Modifier.height(16.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .glass(RoundedCornerShape(26.dp))
                .padding(18.dp)
        ) {
            Text("Battery", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
            Text("$battery%", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.25f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(battery / 100f)
                        .fillMaxHeight()
                        .background(Color.White)
                )
            }
        }
    }
}

@Composable
fun HomeGrid(
    apps: List<AppItem>,
    editing: Boolean,
    onOpen: (AppItem) -> Unit,
    onEdit: () -> Unit,
    onRemove: (AppItem) -> Unit
) {
    val rows = apps.chunked(4)
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 12.dp)
    ) {
        for (i in 0 until 6) {
            val row = rows.getOrNull(i).orEmpty()
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                for (j in 0 until 4) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        row.getOrNull(j)?.let { a ->
                            AppIcon(
                                app = a,
                                editing = editing,
                                size = 60.dp,
                                showLabel = true,
                                onOpen = { onOpen(a) },
                                onEdit = onEdit,
                                onRemove = { onRemove(a) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LibraryCard(name: String, list: List<AppItem>, onOpen: (AppItem) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(28.dp))
            .padding(12.dp)
    ) {
        Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        list.take(4).chunked(2).forEach { r ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                r.forEach { a ->
                    Image(
                        bitmap = a.icon,
                        contentDescription = a.label,
                        modifier = Modifier
                            .padding(4.dp)
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpen(a) }
                    )
                }
            }
        }
    }
}

@Composable
fun AppLibrary(apps: List<AppItem>, onOpen: (AppItem) -> Unit) {
    var q by remember { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .glass(RoundedCornerShape(24.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            if (q.isEmpty()) {
                Text("App Library", color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp)
            }
            BasicTextField(
                value = q,
                onValueChange = { q = it },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(14.dp))
        if (q.isBlank()) {
            val groups = remember(apps) {
                apps.groupBy { categoryName(it.category) }.toList().sortedBy { it.first }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(groups) { g -> LibraryCard(g.first, g.second, onOpen) }
            }
        } else {
            val res = apps.filter { it.label.contains(q, ignoreCase = true) }
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(res) { a ->
                    AppIcon(
                        app = a,
                        editing = false,
                        size = 60.dp,
                        showLabel = true,
                        onOpen = { onOpen(a) },
                        onEdit = {},
                        onRemove = {}
                    )
                }
            }
        }
    }
}

@Composable
fun GlassHome(refresh: Int, homeSignal: Int) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf(emptyList<AppItem>()) }
    var editing by remember { mutableStateOf(false) }

    val overlayOk = remember(refresh) { Settings.canDrawOverlays(ctx) }
    val homeOk = remember(refresh) { isDefaultHome(ctx) }
    val needSetup = !overlayOk || !homeOk
    val rolePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    LaunchedEffect(refresh) {
        apps = withContext(Dispatchers.Default) { loadApps(ctx) }
    }

    val homePages = remember(apps) { apps.chunked(24) }
    val total = homePages.size + 2
    val pager = rememberPagerState(initialPage = if (needSetup) 0 else 1) { total }
    val scope = rememberCoroutineScope()
    val dock = remember(apps) { dockApps(ctx, apps) }
    val blurR by animateDpAsState(if (CCState.open) 22.dp else 0.dp, label = "ccblur")

    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            editing = false
            pager.animateScrollToPage(1)
        }
    }

    BackHandler {
        if (editing) editing = false else scope.launch { pager.animateScrollToPage(1) }
    }

    fun open(a: AppItem) {
        ctx.packageManager.getLaunchIntentForPackage(a.pkg)?.let { ctx.startActivity(it) }
    }

    fun uninstall(a: AppItem) {
        ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.pkg}")))
    }

    fun askHome() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = ctx.getSystemService(Context.ROLE_SERVICE) as RoleManager
                if (rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    rolePicker.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
                    return
                }
            }
            ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: Exception) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }

    fun askOverlay() {
        try {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
            )
        } catch (_: Exception) {
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .blur(blurR)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.25f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.40f)
                    )
                )
            )
    ) {
        Column(Modifier.fillMaxSize()) {
            HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
                when {
                    page == 0 -> TodayPage(
                        onSearch = { scope.launch { pager.animateScrollToPage(total - 1) } },
                        overlayOk = overlayOk,
                        homeOk = homeOk,
                        onOverlay = { askOverlay() },
                        onHome = { askHome() }
                    )
                    page == total - 1 -> AppLibrary(apps, ::open)
                    else -> HomeGrid(
                        apps = homePages[page - 1],
                        editing = editing,
                        onOpen = ::open,
                        onEdit = { editing = true },
                        onRemove = ::uninstall
                    )
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(total) { i ->
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = if (i == pager.currentPage) 1f else 0.4f))
                    )
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .glass(RoundedCornerShape(34.dp))
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                dock.forEach { a ->
                    AppIcon(
                        app = a,
                        editing = editing,
                        size = 58.dp,
                        showLabel = false,
                        onOpen = { open(a) },
                        onEdit = { editing = true },
                        onRemove = {}
                    )
                }
            }
        }

        if (editing) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .glass(RoundedCornerShape(50))
                    .clickable { editing = false }
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text("Done", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
