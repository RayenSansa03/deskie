package com.deskcompanion.coach.metrics

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetricExtractorTest {
    private val w = 1280
    private val h = 720

    /** Builds a face whose two eyes have the given pixel width and opening; everything else sits at the centre. */
    private fun face(
        eyeWidthPx: Float = 40f,
        eyeOpenPx: Float = 12f,
        faceWidthPx: Float = 400f,
        blend: Map<String, Float> = emptyMap(),
        transform: FloatArray? = null,
    ): RawFace {
        val pts = MutableList(478) { P(0.5f, 0.5f) }
        fun setEye(idx: IntArray, cx: Float, cy: Float) {
            // idx = outer corner, upper1, upper2, inner corner, lower2, lower1
            fun p(dx: Float, dy: Float) = P((cx + dx) / w, (cy + dy) / h)
            pts[idx[0]] = p(-eyeWidthPx / 2, 0f)
            pts[idx[1]] = p(-eyeWidthPx / 6, -eyeOpenPx / 2)
            pts[idx[2]] = p(eyeWidthPx / 6, -eyeOpenPx / 2)
            pts[idx[3]] = p(eyeWidthPx / 2, 0f)
            pts[idx[4]] = p(eyeWidthPx / 6, eyeOpenPx / 2)
            pts[idx[5]] = p(-eyeWidthPx / 6, eyeOpenPx / 2)
        }
        setEye(FaceIdx.RIGHT_EYE, 500f, 300f)
        setEye(FaceIdx.LEFT_EYE, 780f, 300f)
        pts[FaceIdx.FACE_LEFT] = P((640 - faceWidthPx / 2) / w, 0.5f)
        pts[FaceIdx.FACE_RIGHT] = P((640 + faceWidthPx / 2) / w, 0.5f)
        return RawFace(pts, blend, transform)
    }

    private fun pose(
        noseY: Float = 0.3f,
        shoulderY: Float = 0.6f,
        tiltDeg: Float = 0f,
        visibility: Float = 0.99f,
    ): RawPose {
        val pts = MutableList(33) { P(0.5f, 0.5f) }
        val halfW = 0.1f // 128 px each side
        val dy = (2 * halfW * w) * tan(tiltDeg * PI.toFloat() / 180f) / h
        pts[PoseIdx.NOSE] = P(0.5f, noseY)
        pts[PoseIdx.RIGHT_SHOULDER] = P(0.5f - halfW, shoulderY - dy / 2)
        pts[PoseIdx.LEFT_SHOULDER] = P(0.5f + halfW, shoulderY + dy / 2)
        return RawPose(pts, MutableList(33) { visibility })
    }

    @Test fun `marks carry face and shoulder points for the on screen overlay`() {
        val m = extract(face(), pose(), poseAt = 10_000).marks!!
        assertEquals(w.toFloat() / h, m.aspect, 0.001f)
        assertEquals(2, m.shoulders.size)
        assertEquals(0.6f, m.shoulders[0].y, 0.001f)
        assertTrue(m.face.isNotEmpty())
        assertNull(extract(null).marks)
    }

    private fun extract(f: RawFace?, p: RawPose? = null, now: Long = 10_000, poseAt: Long? = null) =
        MetricExtractor.extract(now, f, p, poseAt, w, h)

    @Test fun `open eye gives high EAR and closed eye gives low EAR`() {
        assertEquals(0.30f, extract(face(eyeOpenPx = 12f)).ear!!, 0.01f)
        assertEquals(0.05f, extract(face(eyeOpenPx = 2f)).ear!!, 0.01f)
    }

    @Test fun `EAR is the same on a non-square image for the same physical shape`() {
        val square = MetricExtractor.extract(0, face(), null, null, w, h).ear!!
        assertEquals(square, extract(face()).ear!!, 0.0001f)
        // Same pixel geometry would be skewed if we ignored the aspect ratio; 40px wide / 12px open => 0.30
        assertEquals(0.30f, square, 0.01f)
    }

    @Test fun `jaw open is read from the blendshape map`() {
        assertEquals(0.7f, extract(face(blend = mapOf("jawOpen" to 0.7f))).jawOpen!!, 0.0001f)
        assertNull(extract(face()).jawOpen)
    }

    @Test fun `identity transform gives zero pitch and an x rotation gives that angle`() {
        val identity = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        assertEquals(0f, extract(face(transform = identity)).pitchDeg!!, 0.01f)
        val a = 20f * PI.toFloat() / 180f
        val rot = floatArrayOf(1f, 0f, 0f, 0f, 0f, cos(a), -sin(a), 0f, 0f, sin(a), cos(a), 0f, 0f, 0f, 0f, 1f)
        assertEquals(20f, extract(face(transform = rot)).pitchDeg!!, 0.01f)
        assertNull(extract(face(transform = null)).pitchDeg)
    }

    @Test fun `face width is a fraction of the image width`() {
        assertEquals(400f / w, extract(face(faceWidthPx = 400f)).faceWidth!!, 0.001f)
    }

    @Test fun `level shoulders give zero tilt and a tilted line gives its angle`() {
        assertEquals(0f, extract(face(), pose(), poseAt = 10_000).shoulderTiltDeg!!, 0.05f)
        assertEquals(10f, extract(face(), pose(tiltDeg = 10f), poseAt = 10_000).shoulderTiltDeg!!, 0.1f)
        assertEquals(10f, extract(face(), pose(tiltDeg = -10f), poseAt = 10_000).shoulderTiltDeg!!, 0.1f)
    }

    @Test fun `upright is nose to shoulder line distance over shoulder width`() {
        // nose 0.3*720=216px above shoulder line, shoulders 256px apart
        assertEquals(216f / 256f, extract(face(), pose(), poseAt = 10_000).upright!!, 0.01f)
        // slouching: nose drops toward the shoulders
        assertTrue(extract(face(), pose(noseY = 0.45f), poseAt = 10_000).upright!! < 0.5f)
    }

    @Test fun `low visibility pose gives no upright and no tilt`() {
        val m = extract(face(), pose(visibility = 0.2f), poseAt = 10_000)
        assertNull(m.upright)
        assertNull(m.shoulderTiltDeg)
    }

    @Test fun `pose age is reported from its own timestamp`() {
        assertEquals(2_500L, extract(face(), pose(), now = 12_500, poseAt = 10_000).poseAgeMs)
        assertNull(extract(face(), null).poseAgeMs)
    }

    @Test fun `missing face means not present and no face metrics`() {
        val m = extract(null, pose(), poseAt = 10_000)
        assertFalse(m.facePresent)
        assertNull(m.ear); assertNull(m.jawOpen); assertNull(m.pitchDeg); assertNull(m.faceWidth)
        assertNull(m.faceCenterX); assertNull(m.faceCenterY)
        assertNotNull(m.upright) // pose is independent of the face
    }

    @Test fun `face center is the midpoint of the face edges`() {
        val m = extract(face())
        assertEquals(0.5f, m.faceCenterX!!, 0.001f)
        assertEquals(0.5f, m.faceCenterY!!, 0.001f)
    }
}
