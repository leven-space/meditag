// 04 U 形双摇臂（平放打印）：底孔连盒体后铰链座，顶孔连手机夹框耳板
// 打印朝向：整体平贴热床，孔轴垂直床面，免支撑
include <config.scad>

$fn = 48;

module yoke() {
  difference() {
    union() {
      // 底横梁
      translate([0, 0, 0]) rbox(2*YOKE_X + ARM_W, 18, ARM_T, 7);
      // 两条摇臂
      for (s = [-1, 1])
        translate([s*YOKE_X, ARM_L/2, 0])
          rbox(ARM_W, ARM_L + 16, ARM_T, 6);
      // 顶横梁（兼提手）
      translate([0, ARM_L, 0])
        rbox(2*YOKE_X + ARM_W, 20, ARM_T, 7);
    }

    // 减重槽
    for (s = [-1, 1])
      translate([s*YOKE_X, ARM_L/2 + 2, -0.5])
        rbox(6, ARM_L - 48, ARM_T + 1, 3);

    // 底部铰链孔（连盒体）
    for (s = [-1, 1])
      translate([s*YOKE_X, 0, -0.2])
        cylinder(h = ARM_T + 0.4, r = M3_HOLE/2);

    // 顶部倾角轴孔（连夹框耳板）
    for (s = [-1, 1])
      translate([s*YOKE_X, ARM_L, -0.2])
        cylinder(h = ARM_T + 0.4, r = M3_HOLE/2);
  }
}

yoke();
