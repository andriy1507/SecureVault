package dev.spaceapps.secvault.core.testing

import dev.spaceapps.secvault.core.domain.error.VaultError
import dev.spaceapps.secvault.core.domain.model.VaultItem
import dev.spaceapps.secvault.core.domain.model.VaultItemSummary
import dev.spaceapps.secvault.core.domain.model.toSummary
import dev.spaceapps.secvault.core.domain.repository.VaultItemRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In-memory [VaultItemRepository]. [locked] makes [getAll] throw like the real one. */
class FakeVaultItemRepository(
    vararg initial: VaultItem,
) : VaultItemRepository {
    val items = MutableStateFlow(initial.associateBy { it.id })
    var locked = false
    var saveError: Throwable? = null
    val deletedIds = mutableListOf<String>()

    override fun observeSummaries(): Flow<List<VaultItemSummary>> = items.map { m -> m.values.map { it.toSummary() } }

    override suspend fun get(id: String): VaultItem? = items.value[id]

    override suspend fun getAll(): List<VaultItem> {
        if (locked) throw VaultError.Locked()
        return items.value.values.filter { !it.isTrashed }
    }

    override suspend fun save(item: VaultItem) {
        saveError?.let { throw it }
        items.value = items.value + (item.id to item)
    }

    override suspend fun delete(id: String) {
        deletedIds += id
        items.value = items.value - id
    }

    /** Non-suspending read for assertions. */
    fun item(id: String): VaultItem? = items.value[id]
}
