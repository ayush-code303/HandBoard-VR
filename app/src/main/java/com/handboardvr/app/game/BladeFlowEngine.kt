package com.handboardvr.app.game

import com.handboardvr.app.core.Vec3
import com.handboardvr.app.tracking.HandState
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

data class FlowBlock(
    val id: Int,
    var position: Vec3,
    val isCyan: Boolean,
    val size: Float = 0.42f,
    val speed: Float = 2.6f,
    var sliced: Boolean = false
)

data class SplitParticle(
    var position: Vec3,
    var velocity: Vec3,
    val isCyan: Boolean,
    var life: Float = 1.0f
)

/**
 * BladeFlow: original serene riverside sunrise block-cutting mini-game.
 * Features fist/pinch katana grip, glowing ribbon trail, split-half physics,
 * combo multiplier, beginner tutorial phase, and calm ambient nature soundscape.
 */
class BladeFlowEngine(
    private val onSlice: (score: Int, combo: Int) -> Unit,
    private val onMiss: () -> Unit
) {
    val blocks = mutableListOf<FlowBlock>()
    val splitParticles = mutableListOf<SplitParticle>()
    val bladeTrail = ArrayDeque<Vec3>()

    var score: Int = 0
        private set
    var combo: Int = 0
        private set
    var maxCombo: Int = 0
        private set
    var slicedCount: Int = 0
        private set
    var tutorialActive: Boolean = true
    var difficultySpeed: Float = 2.6f

    private var spawnTimer = 0f
    private var nextId = 1
    private var lastBladePos = Vec3(0f, 1.5f, -1.35f)

    fun reset(showTutorial: Boolean) {
        blocks.clear()
        splitParticles.clear()
        bladeTrail.clear()
        score = 0
        combo = 0
        maxCombo = 0
        slicedCount = 0
        spawnTimer = 0.6f
        tutorialActive = showTutorial
    }

    fun step(dtSec: Float, hand: HandState) {
        val dt = dtSec.coerceIn(0.004f, 0.05f)
        val bladePos = Vec3(
            x = (hand.pointerX - 0.5f) * 2.4f,
            y = 1.5f - (hand.pointerY - 0.5f) * 1.4f,
            z = -1.35f
        )
        val swingSpeed = hypot(bladePos.x - lastBladePos.x, bladePos.y - lastBladePos.y) / dt
        lastBladePos = bladePos

        bladeTrail.addLast(bladePos)
        while (bladeTrail.size > 16) bladeTrail.removeFirst()

        // Spawn blocks at a calm rhythm
        spawnTimer -= dt
        if (spawnTimer <= 0f) {
            spawnTimer = if (tutorialActive) 2.2f else (1.35f - (score / 1200f) * 0.4f).coerceAtLeast(0.75f)
            val laneX = when (Random.nextInt(3)) {
                0 -> -0.68f
                1 -> 0f
                else -> 0.68f
            }
            val laneY = 1.28f + Random.nextFloat() * 0.52f
            blocks.add(
                FlowBlock(
                    id = nextId++,
                    position = Vec3(laneX, laneY, -9.5f),
                    isCyan = Random.nextBoolean(),
                    speed = if (tutorialActive) 1.9f else difficultySpeed
                )
            )
        }

        // Advance blocks & check slice collision
        val iter = blocks.iterator()
        while (iter.hasNext()) {
            val b = iter.next()
            b.position = b.position + Vec3(0f, 0f, b.speed * dt)

            val inStrikeZone = b.position.z in -2.1f..-0.75f
            val dx = abs(bladePos.x - b.position.x)
            val dy = abs(bladePos.y - b.position.y)
            val hit = inStrikeZone && dx < (b.size * 0.85f) && dy < (b.size * 0.85f) &&
                (swingSpeed > 0.35f || hand.isFist || hand.isPinching)

            if (hit) {
                combo++
                if (combo > maxCombo) maxCombo = combo
                slicedCount++
                score += 100 * combo.coerceAtMost(8)
                if (tutorialActive && slicedCount >= 3) tutorialActive = false
                spawnSplitHalves(b)
                onSlice(score, combo)
                iter.remove()
            } else if (b.position.z > 0.25f) {
                combo = 0
                onMiss()
                iter.remove()
            }
        }

        // Update split debris particles
        val pIter = splitParticles.iterator()
        while (pIter.hasNext()) {
            val p = pIter.next()
            p.position = p.position + p.velocity * dt
            p.velocity = p.velocity + Vec3(0f, -2.4f * dt, 0f)
            p.life -= dt * 1.4f
            if (p.life <= 0f) pIter.remove()
        }
    }

    private fun spawnSplitHalves(block: FlowBlock) {
        splitParticles.add(SplitParticle(block.position, Vec3(-1.4f, 0.9f, -0.4f), block.isCyan))
        splitParticles.add(SplitParticle(block.position, Vec3(1.4f, 0.7f, -0.4f), block.isCyan))
    }
}
