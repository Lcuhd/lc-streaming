package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.FavoriteContentType
import com.lcplayer.windows.repository.WindowsDeviceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.*

class LiveTvFavoritesTest {

    private lateinit var tempDir: File
    private lateinit var identityStorage: WindowsIdentityStorage
    private lateinit var repository: WindowsDeviceRepository
    private lateinit var viewModel: ActivationViewModel

    @BeforeTest
    fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "lcplayer_livetv_fav_test_${System.nanoTime()}")
        tempDir.mkdirs()
        tempDir.deleteOnExit()
        identityStorage = WindowsIdentityStorage(tempDir)
        repository = WindowsDeviceRepository(identityStorage = identityStorage)
        viewModel = ActivationViewModel(repository, scope = CoroutineScope(Dispatchers.Unconfined), ioDispatcher = Dispatchers.Unconfined)
        viewModel.loadCredentialsSync()
    }

    @AfterTest
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun testVirtualFavoritesCategorySelectionNoXtreamFetch() = runBlocking {
        val listId = "list_fav_test"
        repository.savePrimaryListId(listId)
        viewModel.loadCredentialsSync()

        viewModel.selectLiveCategory("__VIRTUAL_FAVORITES__")

        assertEquals("__VIRTUAL_FAVORITES__", viewModel.uiState.value.selectedLiveCategoryId)
        assertTrue(viewModel.uiState.value.loadingStreamCategoryIds.isEmpty())
    }

    @Test
    fun testFavoriteChannelSelectionAndPersistence() = runBlocking {
        val listId = "list_fav_test_2"
        repository.savePrimaryListId(listId)
        repository.addFavorite(listId, FavoriteContentType.LIVE_TV, "ch_fav_99")

        val favs = repository.getFavoritesForList(listId)
        assertEquals(1, favs.size)
        assertEquals("ch_fav_99", favs[0].contentId)
    }
}
