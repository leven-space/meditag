// 09 通用 NFC 标签座：药瓶 / 异形药用，圆币标签沉槽 + 两条扎带孔
// 打印朝向：平贴热床，免支撑
include <config.scad>

$fn = 40;

module tag_mount() {
  difference() {
    translate([0, 0, 0]) rbox(36, 46, 3, 7);

    // Φ25 圆币标签沉槽
    translate([0, 0, 3 - TAG_DP])
      cylinder(h = TAG_DP + 0.2, r = TAG_D/2);

    // 兼容 22×37 方贴的浅槽（与圆槽同面，二选一粘贴）
    translate([0, 0, 3 - 0.6])
      cube([TAG_SQ_W, 38, 0.8], center = true);

    // 扎带 / 皮筋孔
    for (sy = [-1, 1])
      translate([0, sy*18, -0.2])
        cube([18, 4.5, 3.4], center = true);
  }
}

tag_mount();
