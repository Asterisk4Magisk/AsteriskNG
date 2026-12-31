// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.AppState

@Dao
internal abstract class AppStateDao {
    @Transaction
    open suspend fun loadState(): PersistedAppState {
        return PersistedAppState(
            subscriptionGroups = findSubscriptionGroups(),
            proxyServers = findProxyServerList(),
            routingRules = findRoutingRules(),
            proxyAppListSelectedApps = findProxyAppListSelectedApps(),
        )
    }

    @Transaction
    open suspend fun saveState(previousState: AppState, nextState: AppState, replaceAll: Boolean) {
        if (replaceAll || previousState.subscriptionGroups != nextState.subscriptionGroups) {
            replaceList(
                nextState.subscriptionGroups.mapIndexed(SubscriptionGroupEntity::from),
                ::deleteSubscriptionGroups,
                ::insertSubscriptionGroups,
            )
        }

        if (replaceAll || !previousState.proxyServers.hasSamePersistedContent(nextState.proxyServers)) {
            replaceList(
                nextState.proxyServers.mapIndexed(ProxyServerEntity::from),
                ::deleteProxyServerList,
                ::insertProxyServerList,
            )
        }

        if (replaceAll || previousState.routeRules != nextState.routeRules) {
            replaceList(
                nextState.routeRules.mapIndexed(RouteRuleEntity::from),
                ::deleteRoutingRules,
                ::insertRoutingRules,
            )
        }

        if (replaceAll || previousState.proxyAppListSelectedApps != nextState.proxyAppListSelectedApps) {
            replaceList(
                nextState.proxyAppListSelectedApps.mapIndexed { index, packageKey ->
                    ProxyAppListSelectedAppEntity(position = index, packageKey = packageKey)
                },
                ::deleteProxyAppListSelectedApps,
                ::insertProxyAppListSelectedApps,
            )
        }
    }

    @Query("SELECT * FROM subscription_groups ORDER BY position ASC")
    protected abstract suspend fun findSubscriptionGroups(): List<SubscriptionGroupEntity>

    @Query("SELECT * FROM proxy_servers ORDER BY position ASC")
    protected abstract suspend fun findProxyServerList(): List<ProxyServerEntity>

    @Query("SELECT * FROM routing_rules ORDER BY position ASC")
    protected abstract suspend fun findRoutingRules(): List<RouteRuleEntity>

    @Query("SELECT * FROM proxy_app_list_selected_apps ORDER BY position ASC")
    protected abstract suspend fun findProxyAppListSelectedApps(): List<ProxyAppListSelectedAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertSubscriptionGroups(entities: List<SubscriptionGroupEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertProxyServerList(entities: List<ProxyServerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertRoutingRules(entities: List<RouteRuleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertProxyAppListSelectedApps(entities: List<ProxyAppListSelectedAppEntity>)

    @Query("DELETE FROM subscription_groups")
    protected abstract suspend fun deleteSubscriptionGroups()

    @Query("DELETE FROM proxy_servers")
    protected abstract suspend fun deleteProxyServerList()

    @Query("DELETE FROM routing_rules")
    protected abstract suspend fun deleteRoutingRules()

    @Query("DELETE FROM proxy_app_list_selected_apps")
    protected abstract suspend fun deleteProxyAppListSelectedApps()

    private suspend fun <E> replaceList(
        entities: List<E>,
        deleteAll: suspend () -> Unit,
        insert: suspend (List<E>) -> Unit,
    ) {
        deleteAll()
        insert(entities)
    }
}
