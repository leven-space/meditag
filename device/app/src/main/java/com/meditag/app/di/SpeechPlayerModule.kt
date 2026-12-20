package com.meditag.app.di

import com.meditag.app.speech.AssetVoiceGuide
import com.meditag.app.speech.MediaPlayerSpeechPlayer
import com.meditag.presentation.speech.SpeechPlayer
import com.meditag.presentation.speech.VoiceGuide
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 语音端口装配：presentation 只认识接口，播放/引导实现留在 app 层。
 * 取景引导优先播 assets/voice 预渲染短句（AssetVoiceGuide），未收录文案回退系统 TTS。
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SpeechPlayerModule {

    @Binds
    @Singleton
    abstract fun bindSpeechPlayer(impl: MediaPlayerSpeechPlayer): SpeechPlayer

    @Binds
    @Singleton
    abstract fun bindVoiceGuide(impl: AssetVoiceGuide): VoiceGuide
}
