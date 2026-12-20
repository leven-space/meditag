#!/usr/bin/env python3
"""预渲染取景引导固定短句 → device/app/src/main/assets/voice/*.m4a + manifest.json

为什么要预渲染：引导语是封闭短句集合（29 句），随 APK 携带十几 KB/句的 AAC 音频，
比在手机上塞 100MB+ 语音模型或依赖各 ROM 自带系统 TTS 更稳、更快、音色统一。

引擎（二选一）：
  --engine say    macOS 自带中文语音（立即可用；本仓库当前资产即由 Tingting 生成，作占位/兜底）
  --engine qwen3  开源 Qwen3-TTS（Apache-2.0，经 mlx-audio 在本机 Apple Silicon 上离线合成）
                  准备：uv venv .venv-tts && uv pip install --python .venv-tts/bin/python mlx-audio
                  国内下载模型可设 HF_ENDPOINT=https://hf-mirror.com
                  推荐音色：Vivian / Serena（普通话女声），用 --instruct 控制语气与语速

用法：
  python3 device/scripts/prerender_voice_guidance.py --engine say --voice Tingting --rate 165
  python3 device/scripts/prerender_voice_guidance.py --engine qwen3 \\
      --model mlx-community/Qwen3-TTS-12Hz-0.6B-CustomVoice-8bit \\
      --speaker Vivian --instruct "温暖亲切的普通话女声，像家人一样耐心，语速偏慢"

重要：修改 presentation/.../speech/GuidanceSpeech.kt 的播报文案后，必须同步修改本文件 PHRASES
（顺序与内容一致，共 29 句）并重跑本脚本；漏改的句子会在运行时自动退回系统 TTS 播报。
"""
from __future__ import annotations

import argparse
import json
import shutil
import subprocess
import sys
import tempfile
import wave
from datetime import datetime, timezone
from pathlib import Path

# 与 GuidanceSpeech.prerenderedLines() 一一对应（顺序、标点必须一致）
PHRASES: list[tuple[str, str]] = [
    ("front_intro", "请把药盒的正面放进框里，拿稳一点，会自动拍照"),
    ("photo_empty", "照片读取失败，请重拍这一面"),
    ("finished_all", "6 面都拍好了，正在帮您识别，请稍等"),
    ("finished_partial", "照片拍好了，正在帮您识别，请稍等"),
    ("candidate_ready", "信息已经填好，请核对药名和有效期"),
    ("permission_denied", "需要相机权限才能自动拍照，请在系统设置中允许后重试"),
    ("camera_unavailable", "相机启动失败，请重试或手动填写"),
    ("prompt_front", "请把药盒的正面放进框里，会自动拍照"),
    ("prompt_back", "请把药盒的背面放进框里，会自动拍照"),
    ("prompt_left", "请把药盒的左侧放进框里，会自动拍照"),
    ("prompt_right", "请把药盒的右侧放进框里，会自动拍照"),
    ("prompt_top", "请把药盒的顶面放进框里，会自动拍照"),
    ("prompt_bottom", "请把药盒的底面放进框里，会自动拍照"),
    ("captured_1_to_back", "第 1 面拍好了，请翻到背面，放进框里"),
    ("captured_2_to_left", "第 2 面拍好了，请翻到左侧，放进框里"),
    ("captured_3_to_right", "第 3 面拍好了，请翻到右侧，放进框里"),
    ("captured_4_to_top", "第 4 面拍好了，请翻到顶面，放进框里"),
    ("captured_5_to_bottom", "第 5 面拍好了，请翻到底面，放进框里"),
    ("issue_too_dark", "这里有点暗，请移到亮一点的地方"),
    ("issue_too_bright", "反光太强，请避开强光"),
    ("issue_moving", "请拿稳手机，不要晃动"),
    ("issue_blurry", "画面有点糊，请拿稳或靠近一点"),
    ("issue_too_plain", "框里太空白，请把药盒放进框里"),
    ("issue_no_text", "请把药盒有字的一面朝上，放进框里"),
    ("dup_1_front", "这一面和刚才拍的第 1 面很像，可能已经拍过了，请翻到下一面；如果确实是另一面，请点『仍然拍这一面』"),
    ("dup_2_back", "这一面和刚才拍的第 2 面很像，可能已经拍过了，请翻到下一面；如果确实是另一面，请点『仍然拍这一面』"),
    ("dup_3_left", "这一面和刚才拍的第 3 面很像，可能已经拍过了，请翻到下一面；如果确实是另一面，请点『仍然拍这一面』"),
    ("dup_4_right", "这一面和刚才拍的第 4 面很像，可能已经拍过了，请翻到下一面；如果确实是另一面，请点『仍然拍这一面』"),
    ("dup_5_top", "这一面和刚才拍的第 5 面很像，可能已经拍过了，请翻到下一面；如果确实是另一面，请点『仍然拍这一面』"),
]

DEFAULT_OUT = Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "assets" / "voice"


def run(cmd: list[str]) -> None:
    proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if proc.returncode != 0:
        raise RuntimeError(f"command failed ({proc.returncode}): {' '.join(cmd)}\n{proc.stdout}")


def synth_with_say(text: str, out_aiff: Path, voice: str, rate: int) -> None:
    run(["say", "-v", voice, "-r", str(rate), "-o", str(out_aiff), text])


def synth_with_qwen3(model, text: str, out_wav: Path, speaker: str, instruct: str) -> None:
    import numpy as np

    if hasattr(model, "generate_custom_voice"):
        results = list(
            model.generate_custom_voice(
                text=text,
                speaker=speaker,
                language="Chinese",
                instruct=instruct,
            )
        )
    else:
        # 兼容旧版 mlx-audio：generate(text, voice=..., language=...)
        results = list(model.generate(text=text, voice=speaker, language="Chinese"))
    if not results:
        raise RuntimeError("qwen3-tts produced no audio")
    first = results[0]
    audio = np.asarray(first.audio, dtype=np.float32).reshape(-1)
    sample_rate = int(getattr(first, "sample_rate", 0) or getattr(model, "sample_rate", 0) or 24000)
    pcm = (np.clip(audio, -1.0, 1.0) * 32767.0).astype(np.int16)
    with wave.open(str(out_wav), "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(sample_rate)
        wav.writeframes(pcm.tobytes())


def convert_to_m4a(src: Path, dst: Path, bitrate: int) -> None:
    if not shutil.which("afconvert"):
        raise RuntimeError("afconvert not found (macOS required to encode AAC .m4a)")
    run([
        "afconvert",
        "-f", "m4af",
        "-d", "aac",
        "-b", str(bitrate),
        "-c", "1",
        str(src),
        str(dst),
    ])


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--engine", choices=["say", "qwen3"], default="say")
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT)
    parser.add_argument("--bitrate", type=int, default=48000, help="AAC bitrate (bps), mono")
    parser.add_argument("--voice", default="Tingting", help="say 引擎音色（say -v '?' 查看）")
    parser.add_argument("--rate", type=int, default=165, help="say 语速（默认 165，偏慢适合老人）")
    parser.add_argument("--model", default="mlx-community/Qwen3-TTS-12Hz-0.6B-CustomVoice-8bit")
    parser.add_argument("--speaker", default="Vivian", help="Qwen3-TTS 预置音色：Vivian/Serena/Uncle_Fu/Dylan/Eric")
    parser.add_argument("--instruct", default="温暖亲切的普通话女声，像家人一样耐心，语速偏慢")
    args = parser.parse_args()

    out_dir: Path = args.out
    out_dir.mkdir(parents=True, exist_ok=True)
    for stale in out_dir.glob("*.m4a"):
        stale.unlink()

    model = None
    if args.engine == "qwen3":
        try:
            from mlx_audio.tts.utils import load_model  # type: ignore
        except Exception as exc:  # pragma: no cover - 依赖外部安装
            print(f"mlx-audio 不可用：{exc}\n请先执行：uv pip install mlx-audio", file=sys.stderr)
            return 2
        print(f"加载 Qwen3-TTS 模型 {args.model} …")
        model = load_model(args.model)

    clips: dict[str, str] = {}
    total_bytes = 0
    with tempfile.TemporaryDirectory(prefix="meditag-tts-") as tmp:
        tmp_dir = Path(tmp)
        for phrase_id, text in PHRASES:
            filename = f"{phrase_id}.m4a"
            dst = out_dir / filename
            if args.engine == "say":
                raw = tmp_dir / f"{phrase_id}.aiff"
                synth_with_say(text, raw, args.voice, args.rate)
            else:
                raw = tmp_dir / f"{phrase_id}.wav"
                synth_with_qwen3(model, text, raw, args.speaker, args.instruct)
            convert_to_m4a(raw, dst, args.bitrate)
            total_bytes += dst.stat().st_size
            clips[text] = filename
            print(f"  ✓ {phrase_id:<22} {dst.stat().st_size / 1024:6.1f} KB  {text}")

    manifest = {
        "version": 1,
        "engine": args.engine,
        "voice": args.voice if args.engine == "say" else args.speaker,
        "generatedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "clips": clips,
    }
    manifest_path = out_dir / "manifest.json"
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    print(f"\n完成：{len(clips)} 句 · 音频合计 {total_bytes / 1024:.1f} KB · manifest → {manifest_path}")
    if args.engine == "say":
        print("提示：当前使用 macOS 系统语音（占位音源）。要换成开源 Qwen3-TTS 音色请加 --engine qwen3 重跑。")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
