// 07 NFC 卡套托盘（S/M/L 参数化）：背板 + 三边轨道压边 + 开放端滑入 + 侧边 NFC 标签翼仓
// 用 -D SIZE_IDX=0(S) / 1(M) / 2(L) 选择规格；打印朝向：背板贴床，免支撑
include <config.scad>

SIZE_IDX = 1;
spec = SLEEVE[SIZE_IDX];
SL_BL = spec[1];
SL_BW = spec[2];
SL_BT = spec[3];

SL_L = SL_BL + 2*SLEEVE_BORDER;   // 卡套外长
SL_W = SL_BW + 2*SLEEVE_BORDER;   // 卡套外宽
SL_RAIL = 2.2;
SL_LIP  = 2.2;
SL_RAIL_H = SL_BT + 1.8;          // 药板腔高度
SL_TOP = THIN + SL_RAIL_H;

$fn = 40;

module sleeve_tray() {
  difference() {
    union() {
      // 背板
      translate([0, 0, 0]) rbox(SL_L, SL_W, THIN, 5);

      // 两条长边轨道
      for (sy = [-1, 1])
        translate([0, sy*(SL_W/2 - SL_RAIL/2), THIN])
          rbox(SL_L, SL_RAIL, SL_RAIL_H, 1.2);

      // 固定端轨道（x=-）
      translate([-(SL_L/2 - SL_RAIL/2), 0, THIN])
        rbox(SL_RAIL, SL_W, SL_RAIL_H, 1.2);

      // 长边顶部压边（开放端留出手指缺口，压边整体偏固定端 5mm）
      lip_l = SL_L - 2*SL_RAIL - 12;
      for (sy = [-1, 1])
        translate([-5 - lip_l/2, sy*(SL_W/2 - SL_RAIL - SL_LIP/2), THIN + SL_RAIL_H - 1.4])
          cube([lip_l, SL_LIP, 1.4]);

      // 固定端顶部压边
      translate([-(SL_L/2 - SL_RAIL - SL_LIP/2), -(SL_W - 2*SL_RAIL)/2, THIN + SL_RAIL_H - 1.4])
        cube([SL_LIP, SL_W - 2*SL_RAIL, 1.4]);

      // 侧边 NFC 标签翼仓（与一条长边一体）
      translate([0, SL_W/2 + 9, 0])
        rbox(30, 26, SL_TOP, 6);
    }

    // 标签圆币沉槽（顶面，Φ25.5×1.2）
    translate([0, SL_W/2 + 9, SL_TOP - TAG_DP])
      cylinder(h = TAG_DP + 0.2, r = TAG_D/2);

    // 开放端两条轨道上的端轨舌片槽
    for (sy = [-1, 1])
      translate([SL_L/2 - 6, sy*(SL_W/2 - SL_RAIL/2), THIN + SL_RAIL_H/2])
        cube([15, 5.2, 3.2], center = true);

    // 标签翼上的扎带/挂孔（可选）
    translate([0, SL_W/2 + 19, SL_TOP - 0.2])
      cube([14, 3.2, SL_TOP + 0.4], center = true);
  }
}

sleeve_tray();
