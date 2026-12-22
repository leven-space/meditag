#!/usr/bin/env python3
"""解析 ASCII/Binary STL 的包围盒，用于快速校验 OpenSCAD 导出尺寸。"""
import struct, sys, os

def bbox_ascii(path):
    mn = [1e9]*3; mx = [-1e9]*3; n = 0
    with open(path, errors="ignore") as f:
        for line in f:
            if line.lstrip().startswith("vertex"):
                p = line.split()
                x, y, z = map(float, p[1:4])
                for i, v in enumerate((x, y, z)):
                    mn[i] = min(mn[i], v); mx[i] = max(mx[i], v)
                n += 1
    return mn, mx, n

def bbox_binary(path):
    with open(path, "rb") as f:
        head = f.read(80)
        n = struct.unpack("<I", f.read(4))[0]
        mn = [1e9]*3; mx = [-1e9]*3
        for _ in range(n):
            f.read(12)  # normal
            for _v in range(3):
                x, y, z = struct.unpack("<3f", f.read(12))
                for i, v in enumerate((x, y, z)):
                    mn[i] = min(mn[i], v); mx[i] = max(mx[i], v)
            f.read(2)
    return mn, mx, n*3

for path in sys.argv[1:]:
    try:
        with open(path, "rb") as f:
            head = f.read(5)
        if head == b"solid":
            mn, mx, nv = bbox_ascii(path)
        else:
            mn, mx, nv = bbox_binary(path)
        size = [mx[i]-mn[i] for i in range(3)]
        print(f"{os.path.basename(path):32s} X={size[0]:7.1f} Y={size[1]:7.1f} Z={size[2]:7.1f}  verts={nv}")
    except Exception as e:
        print(f"{os.path.basename(path):32s} ERROR {e}")
