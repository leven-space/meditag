// =====================================================================
// MediTag 智能药盒硬件 · 全局参数（单位 mm）
// 改完本文件后运行 hardware/build.sh 重新导出全部 3MF
// 坐标系约定：X=左右(药板长边方向) Y=前后(老人在 -Y 侧) Z=高度
// =====================================================================

// ---------- 打印工艺 ----------
CLR      = 0.35;   // 滑动/装配单边间隙
WALL     = 2.2;    // 盒体结构壁厚
THIN     = 1.6;    // 卡套/薄板厚度
BASE_T   = 3.0;    // 盒底厚度
DECK_T   = 5.0;    // 扫描台板厚
M3_HOLE  = 3.3;    // M3 穿丝孔
M3_TAP   = 2.5;    // PLA 自攻底孔
NUT_AF   = 5.8;    // M3 螺母对边预留
NUT_T    = 2.2;

// ---------- 手机（Redmi Note 14 Pro，含保护壳包络） ----------
PH_W = 80.0;       // 夹持宽度（裸机 74.42）
PH_L = 166.0;      // 夹持长度（裸机 162.33）
PH_T = 12.0;       // 夹持厚度（裸机 8.4）
PH_BODY_W = 74.42; // Redmi Note 14 Pro 裸机宽
PH_BODY_L = 162.33;// 裸机长
PH_BODY_T = 8.4;   // 裸机厚

// ---------- 外盒体 ----------
BOX_W = 210.0;
BOX_D = 180.0;
BOX_H = 121.0;                 // 扫描台顶面高度
DECK_Z = BOX_H - DECK_T;       // 扫描台板底面 116

// 前置抽屉
DR_W = BOX_W - 2*WALL - 2*CLR; // 204.9
DR_D = BOX_D - WALL - 2*CLR;   // 177.1（前面与盒口齐平）
DR_H = 106.0;                  // 低于扫描台承托台阶(z=112)，避免抽拉干涉
DR_BOT = 2.6;
FASCIA_T = 4.0;

// 抽屉内部布局
SLOT_N      = 8;     // 卡套竖插槽数
BOTTLE_N    = 3;     // 药瓶孔数
BOTTLE_R    = 26.0;  // 药瓶孔半径（Φ52，常见药瓶 ≤Φ50）
BOTTLE_Z    = 20.0;  // 定位板高度
RACK_H      = 58.0;  // 卡套隔板高度
MISC_H      = 42.0;

// ---------- 前部斜面智慧屏托 ----------
WEDGE_W = 172.0;
WEDGE_Y0 = 8.0;      // 前端(低)
WEDGE_Y1 = 42.0;     // 后端(高)
WEDGE_Z0 = BOX_H;
WEDGE_Z1 = 178.0;    // 斜面约 59°

// ---------- U 形摇臂 ----------
YOKE_X    = 92.0;    // 臂中心距之半
ARM_L     = 140.0;   // 底/顶孔中心距
ARM_W     = 14.0;
ARM_T     = 8.0;
PIVOT_Z   = 132.0;   // 盒体后铰链孔中心高
PIVOT_Y   = BOX_D - 15.0;

// ---------- 手机夹框 ----------
CR_W   = 89.0;       // 夹框背板宽
CR_L   = 170.0;      // 夹框背板长
CR_T   = 3.0;
RAIL_H = 11.0;       // 侧边导轨总高
PIVOT_BOSS_Y = 20.0; // 夹框倾角轴位置（靠近手机中部）

// ---------- 扫描台定位框 ----------
SC_W = 176.0;
SC_D = 98.0;
SC_Y = 82.0;

// ---------- NFC 标签 ----------
TAG_D    = 25.5;     // Φ25 圆币标签仓（NTAG213 常见 25mm）
TAG_DP   = 1.2;      // 标签仓深度
TAG_SQ_W = 23.0;     // 兼容 22×37 方贴（槽宽）

// ---------- 卡套规格（泡罩板内腔：长 × 宽 × 板厚） ----------
SLEEVE_BORDER = 8.0; // 四周边框宽度
SLEEVE = [
  // name, 内长 bl, 内宽 bw, 板厚 bt
  ["S", 124.0, 45.0, 4.0],
  ["M", 135.0, 60.0, 5.0],
  ["L", 150.0, 74.0, 6.0]
];

// ---------- 通用圆角盒 ----------
module rr2(w, d, r) {
  r = max(0.1, min(r, w/2 - 0.01, d/2 - 0.01));
  translate([r, 0]) square([w - 2*r, d]);
  translate([0, r]) square([w, d - 2*r]);
  translate([r, r]) circle(r);
  translate([w-r, r]) circle(r);
  translate([r, d-r]) circle(r);
  translate([w-r, d-r]) circle(r);
}

// 圆角长方体，原点在底面中心
module rbox(w, d, h, r = 3.0) {
  translate([-w/2, -d/2, 0]) linear_extrude(h) rr2(w, d, r);
}

// 沿 X 轴的圆柱（铰链/孔），原点在中心
module cyl_x(len, r) {
  rotate([0, 90, 0]) cylinder(h = len, r = r, center = true);
}

// 沿 Y 轴的圆柱
module cyl_y(len, r) {
  rotate([90, 0, 0]) cylinder(h = len, r = r, center = true);
}

// M3 螺母沉孔（从 +Z 面埋入）
module nut_pocket_z() {
  translate([0, 0, -NUT_T]) cube([NUT_AF, NUT_AF, NUT_T + 0.2], center = true);
}
