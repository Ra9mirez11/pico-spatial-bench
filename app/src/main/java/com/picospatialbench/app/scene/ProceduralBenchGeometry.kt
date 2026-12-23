package com.picospatialbench.app.scene

import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Procedural 3D meshes for PICO Spatial Bench:
 * - Flat-shaded faceted gemstone (ideal for judging HDRI studio IBL reflection crispness)
 * - Smooth torus ring (ideal for grazing Fresnel & metallic roughness inspection)
 * - Unit-scaled metric calibration bar & reticle ring
 */
object ProceduralBenchGeometry {

    fun createFacetedGemMesh(
        sides: Int = 8,
        radius: Float = 0.5f,
        height: Float = 1.0f,
        name: String = "bench_gem",
    ): MeshResource {
        val positions = ArrayList<Vector3>(sides * 24)
        val normals = ArrayList<Vector3>(sides * 24)
        val indices = ArrayList<Int>(sides * 24)

        val halfH = height * 0.5f
        val yCrown = halfH * 0.28f
        val yPav = -halfH * 0.28f
        val top = Vector3(0f, halfH, 0f)
        val bot = Vector3(0f, -halfH, 0f)

        val crown = Array(sides) { i ->
            val a = (2.0 * PI * i / sides).toFloat()
            Vector3(cos(a) * radius * 0.74f, yCrown, sin(a) * radius * 0.74f)
        }
        val mid = Array(sides) { i ->
            val a = (2.0 * PI * (i + 0.5) / sides).toFloat()
            Vector3(cos(a) * radius, 0f, sin(a) * radius)
        }
        val pav = Array(sides) { i ->
            val a = (2.0 * PI * i / sides).toFloat()
            Vector3(cos(a) * radius * 0.74f, yPav, sin(a) * radius * 0.74f)
        }

        fun addTri(a: Vector3, b: Vector3, c: Vector3) {
            var n = cross(sub(b, a), sub(c, a))
            val centroid = Vector3((a.x + b.x + c.x) / 3f, (a.y + b.y + c.y) / 3f, (a.z + b.z + c.z) / 3f)
            val flip = dot(n, centroid) < 0f
            val v1 = if (flip) c else b
            val v2 = if (flip) b else c
            if (flip) n = Vector3(-n.x, -n.y, -n.z)
            val nn = normalize(n)

            val base = positions.size
            positions.add(a); positions.add(v1); positions.add(v2)
            normals.add(nn); normals.add(nn); normals.add(nn)
            indices.add(base); indices.add(base + 1); indices.add(base + 2)
        }

        for (i in 0 until sides) {
            val next = (i + 1) % sides
            addTri(top, crown[next], crown[i])
            addTri(crown[i], crown[next], mid[i])
            addTri(crown[next], mid[next], mid[i])
            addTri(mid[i], pav[next], pav[i])
            addTri(mid[i], mid[next], pav[next])
            addTri(bot, pav[i], pav[next])
        }

        return MeshResource.createWithMeshModel(
            MeshModel(positions = positions, triangleIndices = indices, normals = normals),
            name = name,
        )
    }

    fun createTorusMesh(
        majorRadius: Float = 0.36f,
        minorRadius: Float = 0.13f,
        majorSegments: Int = 56,
        minorSegments: Int = 24,
        name: String = "bench_torus",
    ): MeshResource {
        val positions = ArrayList<Vector3>(majorSegments * minorSegments)
        val normals = ArrayList<Vector3>(majorSegments * minorSegments)
        val indices = ArrayList<Int>(majorSegments * minorSegments * 6)

        for (i in 0 until majorSegments) {
            val theta = (2.0 * PI * i / majorSegments).toFloat()
            val ct = cos(theta)
            val st = sin(theta)
            val cx = ct * majorRadius
            val cz = st * majorRadius
            for (j in 0 until minorSegments) {
                val phi = (2.0 * PI * j / minorSegments).toFloat()
                val cp = cos(phi)
                val sp = sin(phi)
                val nx = ct * cp
                val ny = sp
                val nz = st * cp
                normals.add(Vector3(nx, ny, nz))
                positions.add(Vector3(cx + nx * minorRadius, ny * minorRadius, cz + nz * minorRadius))
            }
        }

        for (i in 0 until majorSegments) {
            val nextI = (i + 1) % majorSegments
            val rowA = i * minorSegments
            val rowB = nextI * minorSegments
            for (j in 0 until minorSegments) {
                val nextJ = (j + 1) % minorSegments
                val a = rowA + j
                val b = rowB + j
                val c = rowB + nextJ
                val d = rowA + nextJ
                indices.add(a); indices.add(b); indices.add(c)
                indices.add(a); indices.add(c); indices.add(d)
            }
        }

        return MeshResource.createWithMeshModel(
            MeshModel(positions = positions, triangleIndices = indices, normals = normals),
            name = name,
        )
    }

    fun createUvSphereMesh(
        radius: Float = 0.48f,
        rings: Int = 24,
        sectors: Int = 36,
        name: String = "bench_sphere",
    ): MeshResource {
        val positions = ArrayList<Vector3>((rings + 1) * (sectors + 1))
        val normals = ArrayList<Vector3>((rings + 1) * (sectors + 1))
        val indices = ArrayList<Int>(rings * sectors * 6)

        for (r in 0..rings) {
            val v = r.toFloat() / rings
            val phi = (v * PI).toFloat()
            val sinP = sin(phi)
            val cosP = cos(phi)
            for (s in 0..sectors) {
                val u = s.toFloat() / sectors
                val theta = (u * 2.0 * PI).toFloat()
                val nx = cos(theta) * sinP
                val ny = cosP
                val nz = sin(theta) * sinP
                normals.add(Vector3(nx, ny, nz))
                positions.add(Vector3(nx * radius, ny * radius, nz * radius))
            }
        }

        val stride = sectors + 1
        for (r in 0 until rings) {
            for (s in 0 until sectors) {
                val a = r * stride + s
                val b = (r + 1) * stride + s
                val c = (r + 1) * stride + s + 1
                val d = r * stride + s + 1
                indices.add(a); indices.add(c); indices.add(b)
                indices.add(a); indices.add(d); indices.add(c)
            }
        }

        return MeshResource.createWithMeshModel(
            MeshModel(positions = positions, triangleIndices = indices, normals = normals),
            name = name,
        )
    }

    fun createBoxMesh(
        width: Float = 0.76f,
        height: Float = 0.76f,
        depth: Float = 0.76f,
        name: String = "bench_box",
    ): MeshResource {
        val hx = width * 0.5f
        val hy = height * 0.5f
        val hz = depth * 0.5f
        val positions = ArrayList<Vector3>(24)
        val normals = ArrayList<Vector3>(24)
        val indices = ArrayList<Int>(36)

        fun addFace(a: Vector3, b: Vector3, c: Vector3, d: Vector3, n: Vector3) {
            val base = positions.size
            positions.add(a); positions.add(b); positions.add(c); positions.add(d)
            repeat(4) { normals.add(n) }
            indices.add(base); indices.add(base + 1); indices.add(base + 2)
            indices.add(base); indices.add(base + 2); indices.add(base + 3)
        }

        // +Z front
        addFace(Vector3(-hx, -hy, hz), Vector3(hx, -hy, hz), Vector3(hx, hy, hz), Vector3(-hx, hy, hz), Vector3(0f, 0f, 1f))
        // -Z back
        addFace(Vector3(hx, -hy, -hz), Vector3(-hx, -hy, -hz), Vector3(-hx, hy, -hz), Vector3(hx, hy, -hz), Vector3(0f, 0f, -1f))
        // +X right
        addFace(Vector3(hx, -hy, hz), Vector3(hx, -hy, -hz), Vector3(hx, hy, -hz), Vector3(hx, hy, hz), Vector3(1f, 0f, 0f))
        // -X left
        addFace(Vector3(-hx, -hy, -hz), Vector3(-hx, -hy, hz), Vector3(-hx, hy, hz), Vector3(-hx, hy, -hz), Vector3(-1f, 0f, 0f))
        // +Y top
        addFace(Vector3(-hx, hy, hz), Vector3(hx, hy, hz), Vector3(hx, hy, -hz), Vector3(-hx, hy, -hz), Vector3(0f, 1f, 0f))
        // -Y bottom
        addFace(Vector3(-hx, -hy, -hz), Vector3(hx, -hy, -hz), Vector3(hx, -hy, hz), Vector3(-hx, -hy, hz), Vector3(0f, -1f, 0f))

        return MeshResource.createWithMeshModel(
            MeshModel(positions = positions, triangleIndices = indices, normals = normals),
            name = name,
        )
    }

    private fun sub(a: Vector3, b: Vector3): Vector3 = Vector3(a.x - b.x, a.y - b.y, a.z - b.z)
    private fun dot(a: Vector3, b: Vector3): Float = a.x * b.x + a.y * b.y + a.z * b.z
    private fun cross(a: Vector3, b: Vector3): Vector3 = Vector3(
        a.y * b.z - a.z * b.y,
        a.z * b.x - a.x * b.z,
        a.x * b.y - a.y * b.x,
    )

    private fun normalize(v: Vector3): Vector3 {
        val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
        return if (len > 1e-6f) Vector3(v.x / len, v.y / len, v.z / len) else Vector3(0f, 1f, 0f)
    }
}
