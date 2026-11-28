package com.example.echo.scene

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.echo.audio.Analyzer
import com.example.echo.data.Settings
import com.google.android.filament.LightManager
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.node.Node
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import kotlin.math.*

data class RoomTheme(val name: String, val wall: Color, val floor: Color, val a: Color, val b: Color)

val RoomThemes = listOf(
    RoomTheme("Neon Violet", Color(0xFF14143A), Color(0xFF0C0C26), Color(0xFFB388FF), Color(0xFF4DE8FF)),
    RoomTheme("Cyber Cyan", Color(0xFF0A2236), Color(0xFF06141F), Color(0xFF4DE8FF), Color(0xFF3D7BFF)),
    RoomTheme("Sakura Night", Color(0xFF2A1238), Color(0xFF170A22), Color(0xFFFF7EB6), Color(0xFFB388FF)),
)

/** Live activity the room reacts to. */
class RoomActivity(val playing: Boolean, val recording: Boolean)

/**
 * The interactive 3D music room. Everything audio-reactive is driven from [Analyzer] inside onFrame,
 * so recomposition is not needed per frame. The character is loaded from [Settings.customModel]
 * when set, otherwise from the bundled assets/models/character.glb.
 */
@Composable
fun RoomScene(
    analyzer: Analyzer,
    settings: Settings,
    activity: RoomActivity,
    tapSignal: Int,
    onCharacterTap: () -> Unit,
    onSpeakerTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val theme = RoomThemes[settings.theme.coerceIn(0, RoomThemes.lastIndex)]

    val cam = rememberCameraNode(engine) {
        position = Position(0f, 0.95f, 3.0f)
        lookAt(Position(0f, 0.55f, 0f))
    }
    val manip = rememberCameraManipulator(
        orbitHomePosition = Position(0f, 0.95f, 3.0f),
        targetPosition = Position(0f, 0.55f, 0f),
    )
    val mainLight = rememberMainLightNode(engine) { intensity = 26_000f }

    val customPath = settings.customModel
    val bundled = if (customPath.isEmpty()) rememberModelInstance(modelLoader, "models/shroomper.glb") else null
    var custom by remember(customPath) { mutableStateOf<io.github.sceneview.model.ModelInstance?>(null) }
    if (customPath.isNotEmpty()) {
        LaunchedEffect(customPath) {
            custom = try {
                modelLoader.createModelInstance(java.nio.ByteBuffer.wrap(java.io.File(customPath).readBytes()))
            } catch (e: Exception) { null }
        }
    }
    val instance = bundled ?: custom
    // VRM 0.x (the bundled character) faces -Z, Blender GLB exports face +Z.
    val yaw = 0f

    val wall = remember(materialLoader, theme) { materialLoader.createColorInstance(theme.wall, 0f, 1f) }
    val floorM = remember(materialLoader, theme) { materialLoader.createColorInstance(theme.floor, 0f, 1f) }
    val neonA = remember(materialLoader, theme) { materialLoader.createColorInstance(theme.a, 0f, 0.4f) }
    val neonB = remember(materialLoader, theme) { materialLoader.createColorInstance(theme.b, 0f, 0.4f) }
    val dark = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFF0E0E1C), 0.5f, 0.4f) }

    val curSettings by rememberUpdatedState(settings)
    val curActivity by rememberUpdatedState(activity)
    val curTap by rememberUpdatedState(tapSignal)
    val speakers = remember { mutableListOf<Node>() }
    var charGroup by remember { mutableStateOf<Node?>(null) }
    val woofers = remember { arrayOfNulls<Node>(2) }
    val bars = remember { arrayOfNulls<Node>(16) }
    val bulbs = remember { arrayOfNulls<Node>(24) }
    var rimA by remember { mutableStateOf<io.github.sceneview.node.LightNode?>(null) }
    var rimB by remember { mutableStateOf<io.github.sceneview.node.LightNode?>(null) }
    var disc by remember { mutableStateOf<Node?>(null) }
    var strip by remember { mutableStateOf<Node?>(null) }
    // jelly state: 0 y, 1 vy, 2 squash, 3 squash vel, 4 rms avg, 5 prev beat, 6 last tap, 7 prev t, 8 last big jump t
    val st = remember { FloatArray(10) }
    var animSpeed by remember { mutableFloatStateOf(1f) }
    val speedCur = remember { floatArrayOf(1f) }
    val notes = remember { arrayOfNulls<Node>(16) }

    SceneView(
        modifier = modifier,
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        cameraNode = cam,
        cameraManipulator = manip,
        mainLightNode = mainLight,
        autoCenterContent = false,
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { _, node ->
                var n: Node? = node
                var spk = false
                while (n != null) { if (speakers.any { it === n }) spk = true; n = n.parent as? Node }
                if (spk) onSpeakerTap() else onCharacterTap()
            }
        ),
        onFrame = { nanos ->
            val t = nanos / 1e9f
            analyzer.tick()
            val s = curSettings
            val act = curActivity
            val k = s.animIntensity
            val react = s.musicReactions && act.playing
            val energy = if (react) (analyzer.rms * 1.5f + analyzer.bass * .6f).coerceIn(0f, 1.3f) else 0f
            val bass = if (react || act.recording) analyzer.bass else 0f
            // baked 2s animation = 120 BPM; scale its speed to the tempo detected in the music
            val tgt = if (react && analyzer.bpm > 0f) (analyzer.bpm / 120f).coerceIn(.5f, 1.6f) else 1f
            speedCur[0] += (tgt - speedCur[0]) * .04f
            if (kotlin.math.abs(speedCur[0] - animSpeed) > .05f) animSpeed = speedCur[0]
            val dt = (t - st[7]).coerceIn(0f, .05f); st[7] = t
            st[4] = st[4] * .995f + analyzer.rms * .005f
            val beatRise = analyzer.beat > .9f && st[5] <= .9f; st[5] = analyzer.beat
            val grounded = st[0] <= 0.001f && st[1] <= 0f
            val kk = .6f + .4f * k
            if (react && beatRise && grounded) {
                // "nice parts": a big hit well above the running average (or a heavy bass drop) -> big jump, other beats -> hop
                val big = (analyzer.rms > st[4] * 1.3f + .05f || analyzer.bass > .75f) && t - st[8] > 1.2f
                if (big) { st[8] = t; st[1] = 2.3f * kk; st[3] = -5f } else st[1] = 1.3f * kk
            }
            if (st[6] != curTap.toFloat()) { st[6] = curTap.toFloat(); if (grounded) { st[1] = 2.0f; st[3] = -4f } }
            if (st[0] > 0f || st[1] > 0f) {
                st[1] -= 9f * dt; st[0] += st[1] * dt
                if (st[0] <= 0f && st[1] < 0f) { st[3] += -st[1] * 1.1f; st[0] = 0f; st[1] = 0f }
            }
            st[3] += (-110f * st[2] - 7f * st[3]) * dt; st[2] = (st[2] + st[3] * dt).coerceIn(-.4f, .5f)

            mainLight.intensity = 20_000f + 50_000f * bass * (if (react) 1f else .4f)

            rimA?.intensity = 60_000f + 250_000f * bass
            rimB?.intensity = 60_000f + 250_000f * analyzer.treble
            charGroup?.let { g ->
                var rx = 0f; var ry = 0f; var rz = 0f
                val wob = if (react) .025f * sin(t * 15f) * energy * k else 0f
                val stretch = (st[1] * .04f).coerceIn(-.15f, .22f)
                var sy = 1f - st[2] + stretch + wob; var sxz = 1f + st[2] * .55f - stretch * .4f - wob * .5f
                if (react) { rz = sin(t * 3.4f) * 5f * energy * k; ry = sin(t * 1.7f) * 10f * energy * k }
                else if (s.idleAnim) {
                    sy += .008f * sin(t * 1.9f); ry = sin(t * .5f) * 4f; rz = sin(t * .7f) * 1.2f
                    if ((t % 6f) < .6f) ry += sin((t % 6f) / .6f * PI.toFloat()) * 9f
                }
                if (act.recording) rx = -5f + sin(t * 2.2f) * 1.5f
                g.position = Position(0f, st[0], 0f)
                g.rotation = Rotation(rx, ry, rz)
                g.scale = Scale(sxz, sy, sxz)
            }
            // music notes drifting out of the headphone cups while music plays
            for (i in 0 until 16) notes[i]?.let { n ->
                val side = if (i % 2 == 0) 1f else -1f
                val life = (t * (.5f + .25f * analyzer.beat) + (i / 2) / 8f) % 1f
                val on = if (react) 1f else 0f
                n.position = Position(side * (.42f + life * 1.1f) + sin(life * 9f + i) * .08f, .3f + st[0] + life * .85f + sin(life * 6f + i) * .05f, .05f + life * .35f)
                val sc = sin(PI.toFloat() * life) * (1.6f + energy * .8f) * on
                n.scale = Scale(sc, sc, sc); n.rotation = Rotation(0f, 0f, sin(i + t * 2f) * 25f)
            }
            for (i in 0..1) woofers[i]?.let { w -> val sc = 1f + .35f * bass; w.scale = Scale(sc, sc, 1f + .6f * bass) }
            for (i in 0 until 16) bars[i]?.let { b ->
                val h = .06f + analyzer.bands[i] * 1.6f
                b.scale = Scale(1f, h, 1f); b.position = Position(b.position.x, h / 2f, b.position.z)
            }
            for (i in 0 until 24) bulbs[i]?.let { b ->
                val ph = i * 1.37f
                val rise = (t * (.05f + analyzer.treble * .25f) + i * .17f) % 1f
                val bx = sin(ph * 3.1f) * 2.6f; val bz = -2.4f + cos(ph * 2.3f) * 3.4f
                b.position = Position(bx + sin(t * .6f + ph) * .15f, .2f + rise * 3.2f, bz)
                val sc = .7f + analyzer.treble * 1.6f + (if (i % 3 == 0) analyzer.beat * .8f else 0f)
                b.scale = Scale(sc, sc, sc)
            }
            disc?.rotation = Rotation(0f, (t * (if (react) 90f + 200f * energy else 8f)) % 360f, 0f)
            strip?.let { it.scale = Scale(1f + .02f * bass, 1f + 2.5f * bass, 1f) }
        },
    ) {
        // ---- coloured accent lights (cyan from the left, magenta rim from behind) ----
        LightNode(type = LightManager.Type.POINT, intensity = 80_000f, position = Position(-1.6f, 1.6f, 1.4f),
            apply = { color(theme.b.red, theme.b.green, theme.b.blue); falloff(7f) }, nodeApply = { rimA = this })
        LightNode(type = LightManager.Type.POINT, intensity = 80_000f, position = Position(1.5f, 1.8f, -1.2f),
            apply = { color(theme.a.red, theme.a.green, theme.a.blue); falloff(7f) }, nodeApply = { rimB = this })

        // ---- room shell (slabs: inner faces are visible from the camera inside) ----
        CubeNode(size = Size(10f, .1f, 10f), center = Position(0f, -.05f, 0f), materialInstance = floorM)
        CubeNode(size = Size(10f, 4.2f, .1f), center = Position(0f, 2.1f, -3.2f), materialInstance = wall)
        CubeNode(size = Size(.1f, 4.2f, 10f), center = Position(-4.5f, 2.1f, 0f), materialInstance = wall)
        CubeNode(size = Size(.1f, 4.2f, 10f), center = Position(4.5f, 2.1f, 0f), materialInstance = wall)
        CubeNode(size = Size(10f, .1f, 10f), center = Position(0f, 4.2f, 0f), materialInstance = wall)
        CubeNode(size = Size(10f, 4.2f, .1f), center = Position(0f, 2.1f, 5f), materialInstance = wall)

        // ---- neon trims ----
        CubeNode(size = Size(9f, .05f, .05f), center = Position(0f, .03f, -3.1f), materialInstance = neonB)
        CubeNode(size = Size(9f, .05f, .05f), center = Position(0f, 3.0f, -3.1f), materialInstance = neonA)
        CubeNode(size = Size(.05f, .05f, 7f), center = Position(-4.4f, 3.0f, 0f), materialInstance = neonB)
        CubeNode(size = Size(.05f, .05f, 7f), center = Position(4.4f, 3.0f, 0f), materialInstance = neonB)
        // bass reactive light strip behind the character
        CubeNode(size = Size(3.2f, .08f, .06f), center = Position(0f, 2.4f, -3.1f), materialInstance = neonA,
            apply = { strip = this })

        // ---- speakers ----
        for ((i, sx) in listOf(-1.6f, 1.6f).withIndex()) {
            CubeNode(size = Size(.6f, 1.2f, .5f), center = Position(sx, .6f, -2.2f), materialInstance = dark,
                apply = { speakers.add(this) })
            Node(position = Position(sx, .45f, -1.92f)) {
                SphereNode(radius = .2f, materialInstance = neonA, apply = { woofers[i] = this; speakers.add(this) })
            }
            Node(position = Position(sx, .95f, -1.92f)) { SphereNode(radius = .08f, materialInstance = neonB) }
        }

        // ---- DJ desk with spinning platter ----
        CubeNode(size = Size(1.3f, .7f, .6f), center = Position(1.25f, .35f, -0.9f), materialInstance = dark)
        Node(position = Position(1.25f, .76f, -0.9f)) {
            CubeNode(size = Size(.45f, .03f, .45f), materialInstance = neonB, apply = { disc = this; speakers.add(this) })
        }
        CubeNode(size = Size(1.3f, .04f, .6f), center = Position(1.25f, .72f, -0.9f), materialInstance = neonA)

        // ---- audio visualizer bars along the back wall ----
        for (i in 0 until 16) {
            val x = -3f + i * 0.4f
            CubeNode(size = Size(.22f, 1f, .1f), materialInstance = if (i % 2 == 0) neonA else neonB,
                position = Position(x, .03f, -3.0f), apply = { bars[i] = this })
        }

        // ---- floating particles ----
        for (i in 0 until 24) SphereNode(radius = .02f, materialInstance = if (i % 2 == 0) neonA else neonB, apply = { bulbs[i] = this })

        // ---- music notes (emitted from the headphones) ----
        for (i in 0 until 16) {
            val mat = if (i % 2 == 0) neonA else neonB
            Node(position = Position(0f, -5f, 0f), scale = Scale(0f), apply = { notes[i] = this }) {
                SphereNode(radius = .045f, materialInstance = mat)
                CubeNode(size = Size(.014f, .16f, .014f), center = Position(.04f, .08f, 0f), materialInstance = mat)
                CubeNode(size = Size(.07f, .02f, .014f), center = Position(.075f, .16f, 0f), materialInstance = mat)
            }
        }

        // ---- companion ----
        Node(apply = { charGroup = this }) {
            if (instance != null) {
                ModelNode(
                    modelInstance = instance,
                    autoAnimate = true,
                    scale = Scale(0.6f),
                    animationSpeed = animSpeed,
                    rotation = Rotation(0f, yaw, 0f),
                )
            } else {
                // placeholder while the GLB loads (or if it cannot be loaded)
                SphereNode(radius = .22f, center = Position(0f, 1.4f, 0f), materialInstance = neonA)
                CubeNode(size = Size(.35f, .8f, .2f), center = Position(0f, .8f, 0f), materialInstance = neonB)
            }
        }
    }
}
