// 08 NFC 卡套滑动端轨（与 07 同 SIZE_IDX）：从开放端滑入，压住药板第四边
include <config.scad>

SIZE_IDX = 1;   // 0=S 1=M 2=L
spec = SLEEVE[SIZE_IDX];
SL_BW = spec[2];
SL_BT = spec[3];

SL_W = SL_BW + 2*SLEEVE_BORDER;
SL_RAIL = 2.2;
SL_LIP  = 2.2;
SL_RAIL_H = SL_BT + 1.8;
SL_TOP = THIN + SL_RAIL_H;

$fn = 40;

module sleeve_endrail() {
  union() {
    // 端轨主体
    translate([0, 0, 0]) rbox(SL_RAIL, SL_W, SL_TOP, 1.2);

    // 顶部内压边
    translate([-(SL_RAIL/2 + SL_LIP/2 - 0.3), -(SL_W - 2*SL_RAIL)/2, SL_TOP - 1.4])
      cube([SL_LIP, SL_W - 2*SL_RAIL, 1.4]);

    // 两条插入舌
    for (sy = [-1, 1]) {
      translate([-6, sy*(SL_W/2 - SL_RAIL/2), THIN + SL_RAIL_H/2])
        cube([12, 4.8, 2.8], center = true);
      // 防退小凸点
      translate([-9, sy*(SL_W/2 - SL_RAIL/2), THIN + SL_RAIL_H/2 + 1.5])
        cube([2.4, 3.2, 0.8], center = true);
    }

    // 外侧防滑纹（3 条浅凸棱）
    for (i = [-1, 0, 1])
      translate([SL_RAIL/2 + 0.3, i*4 - 0.6, SL_TOP/2])
        cube([0.8, 1.2, SL_TOP - 4]);
  }
}

sleeve_endrail();
