#!/usr/bin/env bash
# MediTag 智能药盒硬件 · 一键导出全部打印文件（3MF + 校验用 STL + 预览 PNG）
# 依赖：OpenSCAD（默认 /opt/homebrew/bin/openscad，可用 OPENSCAD 环境变量覆盖）
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SRC="$HERE/openscad"
OUT="$HERE/3mf"
STL="$HERE/build/stl"
PV="$HERE/preview"
OSC="${OPENSCAD:-/opt/homebrew/bin/openscad}"

mkdir -p "$OUT" "$STL" "$PV"
rm -f "$OUT"/*.3mf

echo "== 导出通用零件 =="
for f in 01_box_body 02_deck 03_drawer 04_yoke 05_cradle_back 06_clamp_bar 09_tag_mount; do
  "$OSC" -o "$OUT/$f.3mf" "$SRC/$f.scad"
  "$OSC" -o "$STL/$f.stl"  "$SRC/$f.scad"
  "$OSC" -o "$PV/$f.png" --imgsize=1200,900 --viewall --autocenter \
        --colorscheme=Tomorrow "$SRC/$f.scad" >/dev/null 2>&1
  echo "  $f"
done

echo "== 导出 S/M/L 卡套 =="
for i in 0 1 2; do
  case $i in 0) s=S;; 1) s=M;; 2) s=L;; esac
  "$OSC" -D SIZE_IDX=$i -o "$OUT/07_sleeve_tray_$s.3mf"   "$SRC/07_sleeve_tray.scad"
  "$OSC" -D SIZE_IDX=$i -o "$OUT/08_sleeve_endrail_$s.3mf" "$SRC/08_sleeve_endrail.scad"
  "$OSC" -D SIZE_IDX=$i -o "$STL/07_sleeve_tray_$s.stl"   "$SRC/07_sleeve_tray.scad"
  "$OSC" -D SIZE_IDX=$i -o "$STL/08_sleeve_endrail_$s.stl" "$SRC/08_sleeve_endrail.scad"
  "$OSC" -D SIZE_IDX=$i -o "$PV/07_sleeve_tray_$s.png" --imgsize=1100,800 \
        --viewall --autocenter --colorscheme=Tomorrow "$SRC/07_sleeve_tray.scad" >/dev/null 2>&1
  echo "  sleeve $s"
done

echo "== 装配预览 =="
"$OSC" -D POSE=1 -o "$PV/asm_scan.png" --imgsize=1400,1000 --viewall --autocenter \
      --colorscheme=Tomorrow "$SRC/99_assembly_preview.scad" >/dev/null 2>&1
"$OSC" -D POSE=0 -o "$PV/asm_screen.png" --imgsize=1400,1000 --viewall --autocenter \
      --colorscheme=Tomorrow "$SRC/99_assembly_preview.scad" >/dev/null 2>&1

echo
echo "完成：$OUT 中共 $(ls "$OUT"/*.3mf | wc -l | tr -d ' ') 个 3MF 文件"
python3 "$HERE/check_bbox.py" "$STL"/*.stl
