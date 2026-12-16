/*
 * Copyright (C) 2026 GraphiumOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.qs.panels.shared.model

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.systemui.SysuiTestCase
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class QsFolderModelTest : SysuiTestCase() {

    @Test
    fun add_fillsSlotsInOrder() {
        assertThat(folderOf(5).tiles).containsExactlyElementsIn(specs(5)).inOrder()
    }

    @Test
    fun add_tileAlreadyInFolder_noChange() {
        val folder = folderOf(3)

        assertThat(folder.add(spec(1))).isEqualTo(folder)
    }

    @Test
    fun add_fullFolder_noChange() {
        val folder = folderOf(QsFolderModel.CAPACITY)

        assertThat(folder.add(spec(100))).isEqualTo(folder)
    }

    @Test
    fun places_firstFourTilesTakeOnePlaceEach() {
        assertThat(QsFolderModel.places((1..4).toList()))
            .containsExactly(listOf(1), listOf(2), listOf(3), listOf(4))
            .inOrder()
    }

    @Test
    fun places_laterTilesSplitPlacesFromLastToFirst() {
        assertThat(QsFolderModel.places((1..8).toList()))
            .containsExactly(listOf(1), listOf(2), listOf(3, 8), listOf(4, 5, 6, 7))
            .inOrder()
        assertThat(QsFolderModel.places((1..16).toList()))
            .containsExactly(
                listOf(1, 14, 15, 16),
                listOf(2, 11, 12, 13),
                listOf(3, 8, 9, 10),
                listOf(4, 5, 6, 7),
            )
            .inOrder()
    }

    @Test
    fun insert_tileInFolder_movesIt() {
        assertThat(folderOf(3).insert(spec(2), 0).tiles)
            .containsExactly(spec(2), spec(0), spec(1))
            .inOrder()
    }

    @Test
    fun insert_newTile_takesNextSpot() {
        assertThat(folderOf(3).insert(spec(100), 0).tiles.last()).isEqualTo(spec(100))
    }

    @Test
    fun arrange_putsFolderTilesLastInFolderOrder() {
        val folder = QsFolderModel(enabled = true, tiles = listOf(spec(2), spec(0)))

        assertThat(folder.arrange(specs(4)))
            .containsExactly(spec(1), spec(3), spec(2), spec(0))
            .inOrder()
    }

    @Test
    fun packTiles_fillsRowsBesideFolderAndTallTiles() {
        val sizes = listOf(TileSize(1, 2), TileSize(1), TileSize(1))

        val slots = packTiles(sizes, columns = 4, reserved = folderSlot(4))

        assertThat(slots.map { it.row to it.column })
            .containsExactly(0 to 2, 0 to 3, 1 to 3)
            .inOrder()
    }

    @Test
    fun packIntoPages_tallTileMovesToNextPage() {
        val heights = listOf(1, 1, 2)

        val pages = packIntoPages(heights, { TileSize(1, it) }, columns = 2, rows = 2)

        assertThat(pages).containsExactly(listOf(1, 1), listOf(2)).inOrder()
    }

    private fun spec(index: Int) = TileSpec.create("tile$index")

    private fun specs(count: Int) = List(count) { spec(it) }

    private fun folderOf(count: Int) =
        specs(count).fold(QsFolderModel(enabled = true)) { folder, spec -> folder.add(spec) }
}
