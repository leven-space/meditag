// 01 盒体底座：底板 + 左/右/后墙 + 抽屉口 + 扫描台承托台阶 + 后摇臂铰链座
// 打印朝向：底板贴床，正常放置，无需支撑
include <config.scad>

$fn = 48;

module box_body() {
  difference() {
    union() {
      // 底板
      translate([0, BOX_D/2, 0]) rbox(BOX_W, BOX_D, BASE_T, 6);

      // 左右墙
      translate([-BOX_W/2 + WALL/2, BOX_D/2, BASE_T])
        rbox(WALL, BOX_D, DECK_Z - BASE_T, 2);
      translate([ BOX_W/2 - WALL/2, BOX_D/2, BASE_T])
        rbox(WALL, BOX_D, DECK_Z - BASE_T, 2);

      // 后墙
      translate([0, BOX_D - WALL/2, BASE_T])
        rbox(BOX_W - 2*WALL, WALL, DECK_Z - BASE_T, 2);

      // 扫描台承托台阶（左/右/后），台面落在 z=DECK_Z
      ledge_h = DECK_T - 1.0;  // 4
      ledge_d = BOX_D - 2*WALL - 2;
      translate([-BOX_W/2 + WALL + 3, WALL + 1, DECK_Z - ledge_h])
        cube([6, ledge_d, ledge_h]);
      translate([ BOX_W/2 - WALL - 3, WALL + 1, DECK_Z - ledge_h])
        cube([6, ledge_d, ledge_h]);
      translate([-(BOX_W - 2*WALL - 2)/2, BOX_D - WALL - 3, DECK_Z - ledge_h])
        cube([BOX_W - 2*WALL - 2, 6, ledge_h]);

      // 后摇臂铰链座（左右）+ 加强筋
      for (s = [-1, 1]) {
        translate([s*YOKE_X, PIVOT_Y, BOX_H])
          rbox(16, 22, PIVOT_Z - BOX_H + 11, 3);   // z:121..143
        translate([s*YOKE_X - 8, PIVOT_Y - 13, BOX_H])
          cube([16, 12, 12]);                        // 前侧加强筋
        translate([s*YOKE_X - 8, PIVOT_Y + 7, BOX_H])
          cube([16, 8, 10]);                         // 后侧加强筋
      }
    }

    // 抽屉腔（前端开口；底面略微下移避免共面闪烁）
    translate([-(DR_W + 0.4)/2, -1, BASE_T - 0.1])
      cube([DR_W + 0.4, DR_D + 2, DR_H + 1.2]);

    // 铰链 M3 孔 + 外侧 M3 螺母沉孔
    for (s = [-1, 1]) {
      translate([s*YOKE_X, PIVOT_Y, PIVOT_Z])
        cyl_x(26, M3_HOLE/2);
      translate([s*(YOKE_X + 8 - NUT_T/2), PIVOT_Y, PIVOT_Z])
        rotate([0, 90, 0]) cylinder(h = NUT_T + 0.4, r = 3.5, $fn = 6);
    }

    // 扫描台固定螺丝的墙体底孔（左右墙各 2）
    for (sx = [-1, 1])
      for (yy = [30, 150])
        translate([sx*(BOX_W/2 - WALL/2), yy, DECK_Z - 14])
          cylinder(h = 16, r = M3_TAP/2);
  }
}

box_body();
