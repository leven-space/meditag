// 02 扫描台面板（独立件，平放打印）：台面 + 药板定位框 + 前斜智慧屏托 + 铭牌
include <config.scad>

$fn = 48;

module deck() {
  difference() {
    union() {
      // 台面板
      translate([0, BOX_D/2, 0]) rbox(BOX_W, BOX_D, DECK_T, 6);

      // 药板定位框（适配最大 L 卡套 172×96，小规格居中放置）
      for (sx = [-1, 1])
        translate([sx*SC_W/2 - 1.5, SC_Y - SC_D/2, DECK_T]) cube([3, SC_D, 3]);
      for (sy = [-1, 1])
        translate([-SC_W/2, SC_Y + sy*SC_D/2 - 1.5, DECK_T]) cube([SC_W, 3, 3]);

      // 铭牌 / 标识（凸起）
      translate([-12, 163, DECK_T + 0.1])
        linear_extrude(1.0)
          text("MEDITAG SCAN", size = 9, halign = "center", valign = "center",
               font = "Liberation Sans:style=Bold");
      translate([88, 163, DECK_T + 0.1])
        linear_extrude(1.0)
          text("NFC", size = 8, halign = "center", valign = "center",
               font = "Liberation Sans:style=Bold");

      // 前部低矮停靠挡条：智慧屏姿态时夹框下端落在此槽内，斜面由夹框自倾形成
      translate([0, 13, DECK_T])
        rbox(WEDGE_W, 16, 9, 3);
      translate([0, 5, DECK_T])
        rbox(WEDGE_W, 4, 14, 1.5);
    }

    // 与盒体连接的螺丝过孔
    for (sx = [-1, 1])
      for (yy = [30, 150])
        translate([sx*(BOX_W/2 - WALL/2), yy, -0.2])
          cylinder(h = DECK_T + 0.4, r = M3_HOLE/2);
  }
}

deck();
