// 05 手机夹框背板：大摄像开窗 + 侧边滑轨 + 底端挡墙 + 倾角轴耳板
// 打印朝向：背板贴床，滑轨朝上，无需支撑
include <config.scad>

$fn = 48;

module cradle_back() {
  difference() {
    union() {
      // 背板
      translate([0, 0, 0]) rbox(CR_W, CR_L, CR_T, 10);

      // 两侧导轨
      for (s = [-1, 1]) {
        translate([s*(CR_W/2 - 2), 2, CR_T])
          rbox(4, 150, RAIL_H, 1.5);
        // 导轨内压边（手机从顶端滑入）
        translate([s*(CR_W/2 - 4.2), 2 - 75, CR_T + RAIL_H - 1.6])
          cube([4.6, 150, 1.6]);
      }

      // 底端固定挡墙（End B，y=+）
      translate([0, CR_L/2 - 3, CR_T])
        rbox(CR_W, 6, RAIL_H, 2);
      translate([-(CR_W - 12)/2, CR_L/2 - 5.5, CR_T + RAIL_H - 1.6])
        cube([CR_W - 12, 5, 1.6]);

      // 顶端夹条螺丝柱（End A，y=-）
      for (s = [-1, 1])
        translate([s*(CR_W/2 - 4.5), -CR_L/2 + 6, CR_T])
          cylinder(h = RAIL_H + 2, r = 4);

      // 倾角轴耳板（伸到摇臂顶孔 ±YOKE_X）
      for (s = [-1, 1]) {
        translate([s*69, PIVOT_BOSS_Y, 0])
          rbox(58, 26, 8, 6);
        // 耳板根部加强
        translate([s*(CR_W/2 - 1 + 4), PIVOT_BOSS_Y - 13, CR_T])
          cube([8, 26, 7]);
      }
    }

    // 顶部大摄像开窗（覆盖左上角模组，免精确对位）
    translate([-36, -82, -0.5])
      linear_extrude(CR_T + 1) rr2(72, 44, 10);

    // 充电线缺口（底端）
    translate([-8, CR_L/2 - 9, 1.5])
      cube([16, 10, 7]);

    // 夹条螺丝底孔（垂直，PLA 自攻 M3）
    for (s = [-1, 1])
      translate([s*(CR_W/2 - 4.5), -CR_L/2 + 6, CR_T - 0.5])
        cylinder(h = RAIL_H + 3, r = M3_TAP/2);

    // 倾角轴孔（沿 X）+ 外侧螺母沉孔
    for (s = [-1, 1]) {
      translate([s*YOKE_X, PIVOT_BOSS_Y, 4])
        cyl_x(16, M3_HOLE/2);
      translate([s*(YOKE_X + 6 - NUT_T/2), PIVOT_BOSS_Y, 4])
        rotate([0, 90, 0]) cylinder(h = NUT_T + 0.4, r = 3.5, $fn = 6);
    }
  }
}

cradle_back();
