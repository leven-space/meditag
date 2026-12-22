// 06 手机顶端夹条：跨在夹框顶端，2 颗 M3×12~14 螺丝锁入背板螺丝柱
// 打印朝向：平贴热床，免支撑
include <config.scad>

$fn = 48;

module clamp_bar() {
  difference() {
    union() {
      translate([0, 0, 0]) rbox(CR_W, 12, 5, 3);
      // 下缘压边（压住手机顶端正面）
      translate([-(CR_W - 14)/2, 3, 0]) cube([CR_W - 14, 3, 2.5]);
    }
    for (s = [-1, 1])
      translate([s*(CR_W/2 - 4.5), 0, -0.2])
        cylinder(h = 5.4, r = M3_HOLE/2);
  }
}

clamp_bar();
