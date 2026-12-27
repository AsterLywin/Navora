package io.github.asterlywin.navora.core.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Pull-to-refresh (the reference player lists: playlist / library / bookmarks) with the
 * Navora identity indicator — black card, cold silver spinner, sharp
 * edge. [onRefresh] must run the surface's real refresh/rescan; the
 * caller owns [isRefreshing] so the indicator tracks the actual work.
 * The child must be scrollable (lazy list/grid) for the pull to engage.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NavoraPullToRefresh(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
        state = state,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
                containerColor = NavoraIdentity.Card,
                color = NavoraIdentity.Silver,
            )
        },
        content = { content() },
    )
}
