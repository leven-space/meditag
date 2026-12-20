package com.meditag.server.controller;

import com.meditag.server.service.SpeechService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SpeechController {

    private final SpeechService service;

    /** 碰一碰播报：文本 → 音频字节。设备拿到后本地播放，不缓存、不落库。 */
    @GetMapping("/speech")
    public ResponseEntity<byte[]> speech(@RequestParam String text) {
        SpeechService.SpeechAudio audio = service.synthesize(text);
        return ResponseEntity.ok()
                .contentType(audio.contentType())
                .cacheControl(CacheControl.noStore())
                .body(audio.data());
    }
}
