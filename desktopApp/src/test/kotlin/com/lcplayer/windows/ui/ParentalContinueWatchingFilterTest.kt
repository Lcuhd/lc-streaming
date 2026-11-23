package com.lcplayer.windows.ui

import com.lcplayer.windows.model.ContentProgressItem
import com.lcplayer.windows.model.ContinueWatchingItem
import com.lcplayer.windows.model.ProgressContentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ParentalContinueWatchingFilterTest {
    private fun item(type: ProgressContentType, id: String) = ContinueWatchingItem(
        progressItem = ContentProgressItem(
            listId = "listA",
            contentType = type,
            contentId = id,
            positionMs = 1_000L,
            durationMs = 10_000L,
            completed = false
        ),
        title = id
    )

    @Test
    fun unknownCategoryIsHiddenWhenItsTypeHasCategoryProtection() {
        val state = ActivationUiState(
            selectedListId = "listA",
            parentalControlEnabled = true,
            protectedContentKeys = listOf("listA:vod:category:catHidden", "listA:series:category:catHidden"),
            continueWatchingList = listOf(item(ProgressContentType.VOD, "movieA"), item(ProgressContentType.SERIES, "seriesA"))
        )
        assertTrue(state.filteredContinueWatchingList.isEmpty())
        assertEquals(2, state.continueWatchingList.size) // historico preservado
    }

    @Test
    fun protectionOnAnotherListDoesNotHideUnknownItems() {
        val state = ActivationUiState(
            selectedListId = "listA",
            parentalControlEnabled = true,
            protectedContentKeys = listOf("listB:vod:category:catHidden"),
            continueWatchingList = listOf(item(ProgressContentType.VOD, "movieA"))
        )
        assertEquals(1, state.filteredContinueWatchingList.size)
    }

    @Test
    fun itemLevelProtectionOnlyHidesThatItem() {
        val state = ActivationUiState(
            selectedListId = "listA",
            parentalControlEnabled = true,
            protectedContentKeys = listOf("listA:vod:item:movieA"),
            continueWatchingList = listOf(item(ProgressContentType.VOD, "movieA"), item(ProgressContentType.VOD, "movieB"))
        )
        assertEquals(listOf("movieB"), state.filteredContinueWatchingList.map { it.progressItem.contentId })
    }

    @Test
    fun authorizedContentSessionShowsItemsWithoutDeletingProgress() {
        val state = ActivationUiState(
            selectedListId = "listA",
            parentalControlEnabled = true,
            isContentUnlocked = true,
            protectedContentKeys = listOf("listA:vod:category:catHidden"),
            continueWatchingList = listOf(item(ProgressContentType.VOD, "movieA"))
        )
        assertEquals(1, state.filteredContinueWatchingList.size)
    }
}
