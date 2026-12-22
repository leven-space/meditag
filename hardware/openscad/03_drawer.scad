// 03 前置抽屉：8 个卡套竖插槽 + 3 个药瓶定位孔 + 杂物格 + 前脸抠手
// 打印朝向：开口朝上，正常放置，无需支撑
include <config.scad>

$fn = 48;

module drawer() {
  difference() {
    union() {
      // 底板
      translate([0, DR_D/2, 0]) rbox(DR_W, DR_D, DR_BOT, 5);

      // 四壁
      translate([-DR_W/2 + WALL/2, DR_D/2, DR_BOT])
        rbox(WALL, DR_D, DR_H, 2);
      translate([ DR_W/2 - WALL/2, DR_D/2, DR_BOT])
        rbox(WALL, DR_D, DR_H, 2);
      translate([0, DR_D - WALL/2, DR_BOT])
        rbox(DR_W - 2*WALL, WALL, DR_H, 2);
      translate([0, WALL/2, DR_BOT])
        rbox(DR_W - 2*WALL, WALL, DR_H, 2);

      // 前脸（盖住盒口，兼作拉手）
      translate([0, -FASCIA_T/2, 0])
        rbox(DR_W + 4, FASCIA_T, 109, 4);

      // 药瓶定位板（前区 y=4..60）
      translate([0, 32, BOTTLE_Z])
        rbox(DR_W - 2*WALL, 56, 3, 3);

      // 杂物格分隔（中区 y=62..84，三格）
      for (sx = [-1, 1])
        translate([sx*DR_W/6 - 1, 62, DR_BOT])
          cube([2, 22, MISC_H]);

      // 卡套竖插区（后区 y=88..170，8 槽）
      rack_y0 = 88;
      rack_y1 = 170;
      pitch = (rack_y1 - rack_y0) / SLOT_N;
      // 前分界板
      translate([-92, rack_y0, DR_BOT])
        cube([184, 2, RACK_H]);
      for (i = [1 : SLOT_N - 1])
        translate([-92, rack_y0 + i*pitch, DR_BOT])
          cube([184, 2, RACK_H]);
    }

    // 前脸抠手孔（长圆槽）
    hull() {
      translate([-17, -FASCIA_T/2, 92])
        rotate([90, 0, 0]) cylinder(h = FASCIA_T + 2, r = 6, center = true);
      translate([ 17, -FASCIA_T/2, 92])
        rotate([90, 0, 0]) cylinder(h = FASCIA_T + 2, r = 6, center = true);
    }

    // 3 个药瓶孔（以抽屉中心为原点）
    for (dx = [-58, 0, 58])
      translate([dx, 32, BOTTLE_Z - 0.5])
        cylinder(h = 4, r = BOTTLE_R);
  }
}

drawer();
