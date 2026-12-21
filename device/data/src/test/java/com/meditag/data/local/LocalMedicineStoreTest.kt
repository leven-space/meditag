package com.meditag.data.local

import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicinePhoto
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class LocalMedicineStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun newStore(): Pair<LocalMedicineStore, File> {
        val root = temp.newFolder("meditag")
        return LocalMedicineStore(root) to root
    }

    @Test
    fun `add with photos persists metadata and files and keeps them across bindTag`() = runBlocking {
        val (store, root) = newStore()
        val front = jpeg(1)
        val back = jpeg(2)

        val saved = store.add(
            medicine = medicine("med-1", "阿托伐他汀钙片"),
            packId = "pack-1",
            photos = listOf(
                MedicinePhoto(MedicineFace.FRONT, front),
                MedicinePhoto(MedicineFace.BACK, back),
            ),
        )

        assertEquals(listOf(MedicineFace.FRONT, MedicineFace.BACK), saved.photos.map { it.face })
        val frontRef = saved.photos.first()
        assertTrue(frontRef.relativePath.startsWith("media/medicines/med-1/"))
        assertTrue(frontRef.relativePath.endsWith(".jpg"))
        assertEquals(front.size.toLong(), frontRef.sizeBytes)
        assertEquals(64, frontRef.sha256?.length)
        val frontFile = store.resolvePhotoFile(frontRef.relativePath)
        assertNotNull("照片文件应可通过相对路径解析", frontFile)
        assertTrue(frontFile!!.readBytes().contentEquals(front))

        val archiveText = File(root, "medicines.json").readText()
        assertTrue(archiveText.contains("\"version\":2"))
        assertTrue(archiveText.contains("\"photos\""))

        val listed = store.list().single()
        assertEquals(2, listed.photos.size)
        assertEquals(frontRef.relativePath, listed.photos.first().relativePath)

        store.bindTag("04A1B2C3", "pack-1")
        val byUid = store.findByUid("04a1b2c3")
        assertEquals("med-1", byUid?.id)
        assertEquals(2, byUid?.photos?.size)
    }

    @Test
    fun `video frames with same face but distinct labels are all stored with timestamps`() = runBlocking {
        val (store, _) = newStore()
        val frames = listOf(
            MedicinePhoto(MedicineFace.FRONT, jpeg(1), label = "正面停留", capturedAtMs = 1_800L),
            MedicinePhoto(MedicineFace.BACK, jpeg(2), label = "旋转中（约 180°）", capturedAtMs = 5_750L),
            MedicinePhoto(MedicineFace.BACK, jpeg(3), label = "背面停留", capturedAtMs = 11_800L),
        )

        val saved = store.add(medicine("med-video", "视频药"), "pack-video", frames)

        assertEquals(listOf("正面停留", "旋转中（约 180°）", "背面停留"), saved.photos.map { it.label })
        assertEquals(listOf(1_800L, 5_750L, 11_800L), saved.photos.map { it.capturedAtMs })
        assertEquals(listOf(MedicineFace.FRONT, MedicineFace.BACK, MedicineFace.BACK), saved.photos.map { it.face })
        assertEquals(saved.photos.map { it.relativePath }, store.list().single().photos.map { it.relativePath })
    }

    @Test
    fun `v1 archive without photos is still readable and next write upgrades to v2`() = runBlocking {
        val (store, root) = newStore()
        File(root, "medicines.json").writeText(
            """
            {
              "version": 1,
              "records": [
                {
                  "id": "old-1",
                  "packId": "pack-old",
                  "name": "旧档案药",
                  "expiryDate": "2027-03",
                  "source": "manual",
                  "createdAtEpochMs": 100
                }
              ]
            }
            """.trimIndent(),
        )

        val old = store.list().single()
        assertEquals("旧档案药", old.name)
        assertTrue(old.photos.isEmpty())

        store.add(medicine("med-2", "新档案药"), "pack-2", listOf(MedicinePhoto(MedicineFace.FRONT, jpeg(3))))

        val text = File(root, "medicines.json").readText()
        assertTrue(text.contains("\"version\":2"))
        val listed = store.list()
        assertEquals(2, listed.size)
        assertTrue(listed.first { it.id == "old-1" }.photos.isEmpty())
        assertEquals(1, listed.first { it.id == "med-2" }.photos.size)
    }

    @Test
    fun `invalid photo is rejected without leaving record or files`() = runBlocking {
        val (store, root) = newStore()

        assertThrows(IOException::class.java) {
            runBlocking {
                store.add(
                    medicine("med-bad", "坏图药"),
                    "pack-bad",
                    listOf(MedicinePhoto(MedicineFace.FRONT, byteArrayOf(1, 2, 3))),
                )
            }
        }

        assertTrue(store.list().isEmpty())
        assertFalse(File(root, "media/medicines/med-bad").exists())
    }

    @Test
    fun `empty photo list stores record without media directory`() = runBlocking {
        val (store, root) = newStore()

        val saved = store.add(medicine("med-3", "手工药"), "pack-3")

        assertTrue(saved.photos.isEmpty())
        assertFalse(File(root, "media/medicines/med-3").exists())
        assertEquals("手工药", store.list().single().name)
    }

    @Test
    fun `pruneOrphans removes unreferenced media directories only`() = runBlocking {
        val (store, root) = newStore()
        store.add(medicine("med-keep", "保留药"), "pack-keep", listOf(MedicinePhoto(MedicineFace.FRONT, jpeg(4))))
        val orphan = File(root, "media/medicines/orphan-1/front_x.jpg")
        orphan.parentFile?.mkdirs()
        orphan.writeBytes(jpeg(5))

        store.list()

        assertFalse(orphan.parentFile!!.exists())
        assertTrue(File(root, "media/medicines/med-keep").exists())
    }

    @Test
    fun `resolvePhotoFile rejects path traversal and missing files`() = runBlocking {
        val (store, root) = newStore()
        val saved = store.add(
            medicine("med-4", "路径药"),
            "pack-4",
            listOf(MedicinePhoto(MedicineFace.FRONT, jpeg(6))),
        )

        assertNotNull(store.resolvePhotoFile(saved.photos.single().relativePath))
        assertNull(store.resolvePhotoFile("../medicines.json"))
        assertNull(store.resolvePhotoFile("media/medicines/med-4/missing.jpg"))
        assertTrue(File(root, "medicines.json").exists())
    }

    private fun medicine(id: String, name: String) = Medicine(
        id = id,
        name = name,
        productionDate = "2025-03",
        expiryDate = "2027-03",
    )

    /** 最小 JPEG 文件头（FF D8 FF）+ 序号，满足存储层的 JPEG 魔数校验。 */
    private fun jpeg(seed: Int): ByteArray = byteArrayOf(
        0xFF.toByte(),
        0xD8.toByte(),
        0xFF.toByte(),
        0xE0.toByte(),
        seed.toByte(),
        seed.toByte(),
    )
}
