// 99 装配预览（不导出打印）：POSE=1 识别俯拍姿态 / POSE=0 前斜智慧屏姿态
// 仅用于检查干涉与对齐：openscad -D POSE=1 -o ../preview/asm_scan.png ...
include <config.scad>
use <01_box_body.scad>
use <02_deck.scad>
use <03_drawer.scad>
use <04_yoke.scad>
use <05_cradle_back.scad>
use <07_sleeve_tray.scad>

POSE = 1;

// 摇臂底铰点 B
B = [0, PIVOT_Y, PIVOT_Z];
// 夹框倾角轴在夹框本地坐标
P = [0, PIVOT_BOSS_Y, 4];

// 摇臂倾角（绕 X）：90=竖直；>90 顶端向前(-Y)倾
yoke_ang = POSE == 1 ? 92 : 140;
// 夹框自倾角：识别=0 水平；智慧屏=58 面朝前上方
cradle_ang = POSE == 1 ? 0 : 58;

arm_dir = [0, cos(yoke_ang), sin(yoke_ang)];
T = [B[0] + ARM_L*arm_dir[0],
     B[1] + ARM_L*arm_dir[1],
     B[2] + ARM_L*arm_dir[2]];

// 夹框平移：先绕自身倾角轴转，再把轴点 P 映射到 T
cradle_t = [T[0] - P[0], T[1] - P[1], T[2] - P[2]];

assembly();

module assembly() {
  // 盒体与抽屉、扫描台
  box_body();
  translate([0, 0, BASE_T]) drawer();
  translate([0, 0, DECK_Z]) deck();

  // 扫描台上放一块 M 卡套验证取景
  if (POSE == 1)
    translate([0, SC_Y, DECK_Z + 0.2]) sleeve_tray();

  // 摇臂
  translate(B)
    rotate([yoke_ang, 0, 0])
      translate([0, 0, -ARM_T/2])
        yoke();

  // 手机夹框（含一个半透明手机包络）
  translate(cradle_t)
    rotate([cradle_ang, 0, 0])
      translate(-P) {
        cradle_back();
        %translate([-PH_BODY_W/2, -PH_BODY_L/2 + 2, CR_T])
          color([0.25, 0.55, 0.95, 0.35])
          cube([PH_BODY_W, PH_BODY_L, PH_BODY_T]);
      }
}
