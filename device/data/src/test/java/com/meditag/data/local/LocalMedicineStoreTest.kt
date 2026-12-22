package com.meditag.data.local

import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.Pack
import com.meditag.domain.model.PackInput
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
    fun `register pack persists new schema with photos under pack id directory`() = runBlocking {
        val (store, root) = newStore()
        val front = jpeg(1)
        val back = jpeg(2)

        val saved = store.registerPack(
            input = input("阿托伐他汀钙片"),
            photos = listOf(
                MedicinePhoto(MedicineFace.FRONT, front),
                MedicinePhoto(MedicineFace.BACK, back),
            ),
        )

        assertEquals("阿托伐他汀钙片", saved.drug.name)
        assertEquals(saved.drug.id, saved.pack.drugId)
        assertTrue(saved.pack.boards.isEmpty())
        assertEquals(listOf(MedicineFace.FRONT, MedicineFace.BACK), saved.pack.photos.map { it.face })
        val frontRef = saved.pack.photos.first()
        assertTrue(frontRef.relativePath.startsWith("media/medicines/${saved.pack.id}/"))
        assertTrue(frontRef.relativePath.endsWith(".jpg"))
        assertEquals(front.size.toLong(), frontRef.sizeBytes)
        assertEquals(64, frontRef.sha256?.length)
        val frontFile = store.resolvePhotoFile(frontRef.relativePath)
        assertNotNull("照片文件应可通过相对路径解析", frontFile)
        assertTrue(frontFile!!.readBytes().contentEquals(front))

        val archiveText = File(root, "medicines.json").readText()
        assertTrue(archiveText.contains("\"version\":1"))
        assertTrue(archiveText.contains("\"drugs\""))
        assertTrue(archiveText.contains("\"packs\""))
        assertTrue(archiveText.contains("\"boards\""))

        val library = store.loadLibrary()
        assertEquals(1, library.drugs.size)
        val listed = library.packs.single()
        assertEquals(2, listed.photos.size)
        assertEquals(frontRef.relativePath, listed.photos.first().relativePath)
    }

    @Test
    fun `same drug group merges into one drug with multiple packs while different spec splits group`() = runBlocking {
        val (store, _) = newStore()

        val first = store.registerPack(input("阿托伐他汀钙片", spec = "20mg", producer = "辉瑞", expiry = "2027-03"))
        val second = store.registerPack(input(" 阿托伐他汀钙片 ", spec = "20mg", producer = "辉瑞", expiry = "2027-09"))
        val otherSpec = store.registerPack(input("阿托伐他汀钙片", spec = "10mg", producer = "辉瑞", expiry = "2027-03"))

        val library = store.loadLibrary()
        assertEquals(2, library.drugs.size)
        assertEquals(3, library.packs.size)
        assertEquals("同药组应并入已有药组", first.drug.id, second.drug.id)
        assertEquals(first.drug.id, second.drug.id)
        assertTrue("规格不同应新建药组", otherSpec.drug.id != first.drug.id)
        assertEquals(2, library.packsOf(first.drug.id).size)
        assertEquals(1, library.packsOf(otherSpec.drug.id).size)
    }

    @Test
    fun `video frames with same face but distinct labels are all stored with timestamps`() = runBlocking {
        val (store, _) = newStore()
        val frames = listOf(
            MedicinePhoto(MedicineFace.FRONT, jpeg(1), label = "正面停留", capturedAtMs = 1_800L),
            MedicinePhoto(MedicineFace.BACK, jpeg(2), label = "旋转中（约 180°）", capturedAtMs = 5_750L),
            MedicinePhoto(MedicineFace.BACK, jpeg(3), label = "背面停留", capturedAtMs = 11_800L),
        )

        val saved = store.registerPack(input("视频药"), frames)

        assertEquals(listOf("正面停留", "旋转中（约 180°）", "背面停留"), saved.pack.photos.map { it.label })
        assertEquals(listOf(1_800L, 5_750L, 11_800L), saved.pack.photos.map { it.capturedAtMs })
        assertEquals(listOf(MedicineFace.FRONT, MedicineFace.BACK, MedicineFace.BACK), saved.pack.photos.map { it.face })
        assertEquals(saved.pack.photos.map { it.relativePath }, store.loadLibrary().packs.single().photos.map { it.relativePath })
    }

    @Test
    fun `old records schema is treated as empty archive and next write uses new schema`() = runBlocking {
        val (store, root) = newStore()
        File(root, "medicines.json").writeText(
            """
            {
              "version": 2,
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

        assertTrue("旧格式不做迁移，按空档案处理", store.loadLibrary().drugs.isEmpty())
        assertTrue(store.loadLibrary().packs.isEmpty())

        store.registerPack(input("新档案药"), listOf(MedicinePhoto(MedicineFace.FRONT, jpeg(3))))

        val text = File(root, "medicines.json").readText()
        assertTrue(text.contains("\"version\":1"))
        assertFalse(text.contains("旧档案药"))
        val library = store.loadLibrary()
        assertEquals(1, library.drugs.size)
        assertEquals("新档案药", library.packs.single().let { library.drugOf(it)?.name })
    }

    @Test
    fun `invalid photo is rejected without leaving record or files`() = runBlocking {
        val (store, root) = newStore()

        assertThrows(IOException::class.java) {
            runBlocking {
                store.registerPack(
                    input("坏图药"),
                    listOf(MedicinePhoto(MedicineFace.FRONT, byteArrayOf(1, 2, 3))),
                )
            }
        }

        assertTrue(store.loadLibrary().packs.isEmpty())
        val mediaDirs = File(root, "media/medicines").listFiles().orEmpty()
        assertTrue(mediaDirs.isEmpty())
    }

    @Test
    fun `empty photo list stores record without media directory`() = runBlocking {
        val (store, root) = newStore()

        val saved = store.registerPack(input("手工药"))

        assertTrue(saved.pack.photos.isEmpty())
        assertFalse(File(root, "media/medicines/${saved.pack.id}").exists())
        assertEquals("手工药", store.loadLibrary().drugs.single().name)
    }

    @Test
    fun `pruneOrphans removes unreferenced media directories only`() = runBlocking {
        val (store, root) = newStore()
        val saved = store.registerPack(input("保留药"), listOf(MedicinePhoto(MedicineFace.FRONT, jpeg(4))))
        val orphan = File(root, "media/medicines/orphan-1/front_x.jpg")
        orphan.parentFile?.mkdirs()
        orphan.writeBytes(jpeg(5))

        store.loadLibrary()

        assertFalse(orphan.parentFile!!.exists())
        assertTrue(File(root, "media/medicines/${saved.pack.id}").exists())
    }

    @Test
    fun `resolvePhotoFile rejects path traversal and missing files`() = runBlocking {
        val (store, root) = newStore()
        val saved = store.registerPack(input("路径药"), listOf(MedicinePhoto(MedicineFace.FRONT, jpeg(6))))

        assertNotNull(store.resolvePhotoFile(saved.pack.photos.single().relativePath))
        assertNull(store.resolvePhotoFile("../medicines.json"))
        assertNull(store.resolvePhotoFile("media/medicines/${saved.pack.id}/missing.jpg"))
        assertTrue(File(root, "medicines.json").exists())
    }

    @Test
    fun `delete pack photo removes file and index reference atomically`() = runBlocking {
        val (store, _) = newStore()
        val saved = store.registerPack(
            input("删图药"),
            listOf(
                MedicinePhoto(MedicineFace.FRONT, jpeg(10)),
                MedicinePhoto(MedicineFace.BACK, jpeg(11)),
            ),
        )
        val firstPath = saved.pack.photos[0].relativePath
        val secondPath = saved.pack.photos[1].relativePath
        val firstFile = store.resolvePhotoFile(firstPath)!!
        assertTrue(firstFile.exists())

        val updated = store.deletePackPhoto(saved.pack.id, firstPath)

        assertEquals(listOf(secondPath), updated?.photos?.map { it.relativePath })
        assertFalse("照片文件应一并删除", firstFile.exists())
        assertNull(store.resolvePhotoFile(firstPath))
        val reloaded = store.loadLibrary().packs.single()
        assertEquals(listOf(secondPath), reloaded.photos.map { it.relativePath })

        // 不属于该盒的路径被拒绝，索引不变
        assertThrows(IOException::class.java) {
            runBlocking { store.deletePackPhoto(saved.pack.id, "media/medicines/other/x.jpg") }
        }
        assertEquals(1, store.loadLibrary().packs.single().photos.size)
        assertNull(store.deletePackPhoto("missing-pack", secondPath))
    }

    @Test
    fun `set pack photo cover moves photo to first and persists ordering`() = runBlocking {
        val (store, _) = newStore()
        val saved = store.registerPack(
            input("封面药"),
            listOf(
                MedicinePhoto(MedicineFace.FRONT, jpeg(12)),
                MedicinePhoto(MedicineFace.BACK, jpeg(13)),
            ),
        )
        val firstPath = saved.pack.photos[0].relativePath
        val secondPath = saved.pack.photos[1].relativePath

        val updated = store.setPackPhotoCover(saved.pack.id, secondPath)

        assertEquals(listOf(secondPath, firstPath), updated?.photos?.map { it.relativePath })
        assertEquals(
            listOf(secondPath, firstPath),
            store.loadLibrary().packs.single().photos.map { it.relativePath },
        )
        assertThrows(IOException::class.java) {
            runBlocking { store.setPackPhotoCover(saved.pack.id, "media/medicines/missing.jpg") }
        }
        assertNull(store.setPackPhotoCover("missing-pack", secondPath))
    }

    @Test
    fun `update pack keeps photos and boards while persisting drug and pack edits`() = runBlocking {
        val (store, _) = newStore()
        val saved = store.registerPack(input("旧药名", expiry = "2027-03"), listOf(MedicinePhoto(MedicineFace.FRONT, jpeg(7))))
        store.setBoardCount(saved.pack.id, 2)
        val packWithBoards = store.loadLibrary().packs.single()
        store.bindBoardTag(packWithBoards.id, packWithBoards.boards.first().id, "UID-EDIT")

        val updated = store.updatePack(
            drug = saved.drug.copy(name = "新药名", spec = "10mg"),
            pack = packWithBoards.copy(expiryDate = "2028-01", traceCode = "690123"),
        )

        assertEquals("新药名", updated.drug.name)
        assertEquals("10mg", updated.drug.spec)
        assertEquals("2028-01", updated.pack.expiryDate)
        assertEquals("690123", updated.pack.traceCode)
        assertEquals(1, updated.pack.photos.size)
        assertEquals(2, updated.pack.boards.size)
        assertEquals("UID-EDIT", updated.pack.boards.first().nfcUid)
        val library = store.loadLibrary()
        assertEquals("新药名", library.drugs.single().name)
        assertEquals(1, library.packs.single().photos.size)
    }

    @Test
    fun `delete pack removes pack and media and cleans drug when no packs remain`() = runBlocking {
        val (store, root) = newStore()
        val first = store.registerPack(input("待删药", expiry = "2027-03"), listOf(MedicinePhoto(MedicineFace.FRONT, jpeg(8))))
        val second = store.registerPack(input("待删药", expiry = "2028-03"))
        assertTrue(File(root, "media/medicines/${first.pack.id}").exists())

        assertTrue(store.deletePack(first.pack.id))

        val afterFirst = store.loadLibrary()
        assertEquals(1, afterFirst.packs.size)
        assertEquals(1, afterFirst.drugs.size)
        assertFalse(File(root, "media/medicines/${first.pack.id}").exists())
        assertEquals(second.pack.id, afterFirst.packs.single().id)

        assertTrue(store.deletePack(second.pack.id))
        assertTrue("药组无剩余盒时一并删除", store.loadLibrary().drugs.isEmpty())
        assertFalse(store.deletePack(second.pack.id))
    }

    @Test
    fun `set board count generates slots keeps ids and refuses shrinking bound boards`() = runBlocking {
        val (store, _) = newStore()
        val saved = store.registerPack(input("多板药"))

        val three = store.setBoardCount(saved.pack.id, 3)!!
        assertEquals(listOf(1, 2, 3), three.boards.map { it.index })
        assertTrue(three.boards.all { it.nfcUid == null })
        val board2Id = three.boards[1].id

        val bound = store.bindBoardTag(saved.pack.id, board2Id, "UID-2")!!
        assertEquals("UID-2", bound.boards.first { it.index == 2 }.nfcUid)

        val again = store.setBoardCount(saved.pack.id, 3)!!
        assertEquals("相同板数应保留原药板 id 与绑定", board2Id, again.boards[1].id)
        assertEquals("UID-2", again.boards[1].nfcUid)

        val two = store.setBoardCount(saved.pack.id, 2)!!
        assertEquals(2, two.boards.size)
        assertEquals(board2Id, two.boards[1].id)

        val error = assertThrows(IllegalArgumentException::class.java) {
            runBlocking { store.setBoardCount(saved.pack.id, 1) }
        }
        assertTrue(error.message!!.contains("第 2 板已贴标签"))
        assertNull(store.setBoardCount("missing", 1))
    }

    @Test
    fun `bind board tag keeps uid globally unique and rewrite replaces old uid`() = runBlocking {
        val (store, _) = newStore()
        val a = store.registerPack(input("药A"))
        val b = store.registerPack(input("药B"))
        val boardsA = store.setBoardCount(a.pack.id, 2)!!.boards
        val boardsB = store.setBoardCount(b.pack.id, 2)!!.boards

        store.bindBoardTag(a.pack.id, boardsA[0].id, "SHARED-UID")
        assertEquals("药A", store.resolveByTagUid("shared-uid")?.drug?.name)

        // 同一 UID 绑定到另一盒另一板：旧绑定被清除
        store.bindBoardTag(b.pack.id, boardsB[1].id, "SHARED-UID")
        val library = store.loadLibrary()
        val packA = library.packs.first { it.id == a.pack.id }
        val packB = library.packs.first { it.id == b.pack.id }
        assertNull(packA.boards[0].nfcUid)
        assertEquals("SHARED-UID", packB.boards[1].nfcUid)
        assertEquals("药B", store.resolveByTagUid("SHARED-UID")?.drug?.name)

        // 同一药板重写：替换旧 UID，旧 UID 不再可反查
        store.bindBoardTag(b.pack.id, boardsB[1].id, "NEW-UID")
        assertEquals("NEW-UID", store.loadLibrary().packs.first { it.id == b.pack.id }.boards[1].nfcUid)
        assertNull(store.resolveByTagUid("SHARED-UID"))
        assertEquals("药B", store.resolveByTagUid("NEW-UID")?.drug?.name)

        assertNull(store.bindBoardTag("missing", boardsB[0].id, "X"))
        assertNull(store.bindBoardTag(b.pack.id, "missing-board", "X"))
    }

    @Test
    fun `resolve by tag uid returns board pack and drug`() = runBlocking {
        val (store, _) = newStore()
        val saved = store.registerPack(input("定位药", expiry = "2027-03"))
        val boards = store.setBoardCount(saved.pack.id, 2)!!.boards
        store.bindBoardTag(saved.pack.id, boards[1].id, "04A1B2C3")

        val tagged = store.resolveByTagUid("04a1b2c3")

        assertNotNull(tagged)
        assertEquals(saved.drug.id, tagged!!.drug.id)
        assertEquals(saved.pack.id, tagged.pack.id)
        assertEquals(2, tagged.board.index)
        assertEquals("04A1B2C3", tagged.board.nfcUid)
    }

    private fun input(
        name: String,
        spec: String? = null,
        producer: String? = null,
        expiry: String? = "2027-03",
    ) = PackInput(
        name = name,
        spec = spec,
        producer = producer,
        productionDate = "2025-03",
        expiryDate = expiry,
        source = "manual",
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
