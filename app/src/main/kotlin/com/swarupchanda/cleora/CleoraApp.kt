package com.swarupchanda.cleora

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.swarupchanda.cleora.ui.image.cleoraImageLoader
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class CleoraApp : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: PlatformContext): ImageLoader = cleoraImageLoader(context)
}
