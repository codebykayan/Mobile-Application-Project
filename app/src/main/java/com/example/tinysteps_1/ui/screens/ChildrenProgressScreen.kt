package com.example.tinysteps_1.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.tinysteps_1.R

@Composable
fun ChildrenProgressRoute(
    onChildClick: (String) -> Unit,
    onTabSelected: (ParentTab) -> Unit,
    viewModel: MyChildrenViewModel = viewModel()
) {
    ChildrenProgressScreen(viewModel.uiState, onChildClick, onTabSelected)
}

@Composable
fun ChildrenProgressScreen(
    uiState: MyChildrenUiState,
    onChildClick: (String) -> Unit,
    onTabSelected: (ParentTab) -> Unit
) {
    Scaffold(
        containerColor = Color(0xFFF7F9FB),
        bottomBar = { ParentBottomBar(ParentTab.CHILDREN, onTabSelected) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (uiState.isLoading) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.primary)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.children_progress_title),
                            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 32.sp, fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.children_progress_subtitle),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 16.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                    if (uiState.errorMessage != null) {
                        item { Text(uiState.errorMessage, color = MaterialTheme.colorScheme.error) }
                    } else if (uiState.children.isEmpty()) {
                        item { Text(stringResource(R.string.children_progress_empty)) }
                    }
                    items(uiState.children, key = { it.id }) { child ->
                        ChildListCard(child = child, onClick = { onChildClick(child.id) })
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}
