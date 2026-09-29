package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Sleek, animated single-line Search Header component.
 *
 * Features:
 * - Strict single-line and compact height (48.dp) enforcement.
 * - Persistent pill shape (RoundedCornerShape(24.dp)) at all times.
 * - Dynamic border highlight and thickness animation on focus or text entry.
 * - Vertically centered search icon and quick clear action button.
 * - Supports an optional trailing action (e.g., standalone Cash Counter button).
 */
@Composable
fun SearchHeader(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholderText: String = "Search customer or service...",
    testTag: String = "tx_search_input",
    onSearch: () -> Unit = {},
    trailingAction: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val searchBarModifier = if (trailingAction != null) {
            Modifier.weight(1f)
        } else {
            Modifier.fillMaxWidth()
        }

        CompactSearchBar(
            searchQuery = searchQuery,
            onSearchQueryChange = onSearchQueryChange,
            placeholderText = placeholderText,
            testTag = testTag,
            onSearch = onSearch,
            modifier = searchBarModifier
        )

        trailingAction?.invoke()
    }
}

/**
 * Standalone compact animated search bar enforcing 48.dp fixed height
 * and single-line ellipsis behavior.
 */
@Composable
fun CompactSearchBar(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholderText: String = "Search customer or service...",
    testTag: String = "tx_search_input",
    onSearch: () -> Unit = {}
) {
    val focusManager = LocalFocusManager.current
    var isSearchFocused by remember { mutableStateOf(false) }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f ||
            MaterialTheme.colorScheme.background == Color(0xFF090D16)

    val isTextEntered = searchQuery.isNotEmpty()
    val searchShape = RoundedCornerShape(24.dp)

    // Dynamic Border Animation on Text Entry & Focus
    val borderWidth by animateDpAsState(
        targetValue = if (isTextEntered || isSearchFocused) 1.5.dp else 1.dp,
        animationSpec = tween(durationMillis = 200),
        label = "search_border_width"
    )

    val borderColor by animateColorAsState(
        targetValue = if (isTextEntered || isSearchFocused) {
            MaterialTheme.colorScheme.primary
        } else {
            if (isDark) Color(0xFF1E283E) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        },
        animationSpec = tween(durationMillis = 200),
        label = "search_border_color"
    )

    BasicTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        modifier = modifier
            .height(48.dp)
            .testTag(testTag)
            .onFocusChanged { isSearchFocused = it.isFocused },
        textStyle = TextStyle(
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            fontWeight = FontWeight.Normal
        ),
        singleLine = true,
        maxLines = 1,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            focusManager.clearFocus()
            onSearch()
        }),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(
                        color = if (isDark) Color(0xFF0F1420) else Color(0xFFF8FAFC),
                        shape = searchShape
                    )
                    .border(
                        width = borderWidth,
                        color = borderColor,
                        shape = searchShape
                    )
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Search icon on the left
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = if (isTextEntered || isSearchFocused) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp)
                )

                Spacer(modifier = Modifier.width(10.dp))

                // Single-line input text & placeholder container with safe descender padding
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 2.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = placeholderText,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            style = TextStyle(
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    innerTextField()
                }

                // Quick clear trailing icon when text is entered
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { onSearchQueryChange("") },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("search_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    )
}
