package com.pocketide.app.ui.preview

import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

@Composable
fun HtmlPreviewScreen(
    html: String,
    fileName: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageTitle by remember { mutableStateOf(fileName) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        // Browser bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF252526))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Language,
                contentDescription = null,
                tint = Color(0xFF4FC3F7),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                pageTitle,
                color = Color.White,
                fontSize = 13.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = {
                    if (html.startsWith("http://") || html.startsWith("https://")) {
                        webViewRef?.reload()
                    } else {
                        webViewRef?.loadDataWithBaseURL("https://pocketide.app", html, "text/html", "UTF-8", null)
                    }
                },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = "Reload",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        HorizontalDivider(color = Color(0xFF333333))

        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    tag = html
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.title?.let { t ->
                                if (t.isNotBlank() && !t.startsWith("data:")) {
                                    pageTitle = t
                                }
                            }
                        }
                    }
                    webChromeClient = WebChromeClient()
                    if (html.startsWith("http://") || html.startsWith("https://")) {
                        loadUrl(html)
                    } else {
                        loadDataWithBaseURL("https://pocketide.app", html, "text/html", "UTF-8", null)
                    }
                    webViewRef = this
                }
            },
            update = { view ->
                webViewRef = view
                if (view.tag != html) {
                    view.tag = html
                    if (html.startsWith("http://") || html.startsWith("https://")) {
                        view.loadUrl(html)
                    } else {
                        view.loadDataWithBaseURL("https://pocketide.app", html, "text/html", "UTF-8", null)
                    }
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )
    }
}
