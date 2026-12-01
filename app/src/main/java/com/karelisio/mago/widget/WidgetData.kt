package com.karelisio.mago.widget

import com.karelisio.mago.data.model.ItemEntity
import com.karelisio.mago.data.model.ListEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * État du widget, lu uniquement dans Room (via le dépôt) : liste choisie
 * ([widgetListId], sinon la plus ancienne), ses articles, et la session
 * (aucune → écran d'attente). Room ne contient déjà que ce que le membre voit.
 */
class WidgetData(
    paired: Flow<Boolean>,
    widgetListId: Flow<String?>,
    lists: Flow<List<ListEntity>>,
    items: (listId: String) -> Flow<List<ItemEntity>>
) {
    /** Cible du widget : pas appairé, ou appairé avec sa liste (null = aucune liste vivante). */
    private sealed interface Target {
        data object NotPaired : Target
        data class Paired(val list: ListEntity?) : Target
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: Flow<WidgetState> =
        combine(paired.distinctUntilChanged(), widgetListId, lists) { isPaired, preferred, all ->
            if (isPaired) Target.Paired(pickWidgetList(all, preferred)) else Target.NotPaired
        }
            .distinctUntilChanged()
            .flatMapLatest { target ->
                when (target) {
                    Target.NotPaired -> flowOf(WidgetState.NotPaired)
                    is Target.Paired -> {
                        val list = target.list
                        if (list == null) {
                            flowOf(WidgetState.NoList)
                        } else {
                            items(list.id).map { buildWidgetState(list, it) }
                        }
                    }
                }
            }
            .distinctUntilChanged()
}
