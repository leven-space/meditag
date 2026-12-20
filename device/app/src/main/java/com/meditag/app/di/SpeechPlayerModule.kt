package com.meditag.app.di

import com.meditag.app.speech.MediaPlayerSpeechPlayer
import com.meditag.presentation.speech.SpeechPlayer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** 语音播放端口装配：presentation 只认识接口，播放实现留在 app 层（依赖 Android MediaPlayer）。 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SpeechPlayerModule {

    @Binds
    @Singleton
    abstract fun bindSpeechPlayer(impl: MediaPlayerSpeechPlayer): SpeechPlayer
}
