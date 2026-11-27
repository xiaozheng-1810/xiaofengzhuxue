"use strict";

// Version 1-L, byte mode, one Reed-Solomon block, fixed mask 0.
function qrModules(value) {
  const size = 21;
  const bytes = new TextEncoder().encode(value);
  if (bytes.length > 17) throw new RangeError("地点码过长");
  const bits = [];
  const append = (number, count) => {
    for (let bit = count - 1; bit >= 0; bit--) bits.push(number >> bit & 1);
  };
  append(4, 4);
  append(bytes.length, 8);
  bytes.forEach(byte => append(byte, 8));
  append(0, 4);
  while (bits.length % 8) bits.push(0);
  for (let pad = 0; bits.length < 152; pad++) append(pad % 2 ? 17 : 236, 8);
  const data = [];
  for (let index = 0; index < bits.length; index += 8) {
    data.push(bits.slice(index, index + 8).reduce((number, bit) => number * 2 + bit, 0));
  }
  const multiply = (a, b) => {
    let result = 0;
    while (b) {
      if (b & 1) result ^= a;
      a = a << 1 ^ (a & 128 ? 285 : 0);
      b >>>= 1;
    }
    return result;
  };
  const generator = [127, 122, 154, 164, 11, 68, 117];
  const remainder = Array(7).fill(0);
  for (const byte of data) {
    const factor = byte ^ remainder.shift();
    remainder.push(0);
    generator.forEach((term, index) => remainder[index] ^= multiply(term, factor));
  }
  bits.length = 0;
  [...data, ...remainder].forEach(byte => append(byte, 8));
  const grid = Array.from({length:size}, () => Array(size).fill(null));
  const set = (x, y, value) => {
    if (x >= 0 && x < size && y >= 0 && y < size) grid[y][x] = Number(Boolean(value));
  };
  for (const [cx, cy] of [[3,3], [17,3], [3,17]]) {
    for (let dy = -4; dy <= 4; dy++) for (let dx = -4; dx <= 4; dx++) {
      const distance = Math.max(Math.abs(dx), Math.abs(dy));
      set(cx + dx, cy + dy, distance !== 2 && distance !== 4);
    }
  }
  for (let index = 8; index < 13; index++) {
    set(index, 6, index % 2 === 0);
    set(6, index, index % 2 === 0);
  }
  const format = index => (0x77c4 >> index) & 1;
  for (let index = 0; index < 6; index++) set(8, index, format(index));
  set(8, 7, format(6));
  set(8, 8, format(7));
  set(7, 8, format(8));
  for (let index = 9; index < 15; index++) set(14 - index, 8, format(index));
  for (let index = 0; index < 8; index++) set(20 - index, 8, format(index));
  for (let index = 8; index < 15; index++) set(8, 6 + index, format(index));
  set(8, 13, 1);
  let index = 0;
  let up = true;
  for (let right = 20; right > 0; right -= 2) {
    if (right === 6) right--;
    for (let row = 0; row < size; row++) {
      const y = up ? 20 - row : row;
      for (let column = right; column >= right - 1; column--) {
        if (grid[y][column] === null) set(column, y, bits[index++] ^ ((column + y) % 2 === 0));
      }
    }
    up = !up;
  }
  return grid;
}

function qrImage(value) {
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = 232;
  const ctx = canvas.getContext("2d");
  ctx.fillStyle = "#fff";
  ctx.fillRect(0, 0, 232, 232);
  ctx.fillStyle = "#111";
  qrModules(value).forEach((row, y) => row.forEach((dark, x) => {
    if (dark) ctx.fillRect((x + 4) * 8, (y + 4) * 8, 8, 8);
  }));
  return '<img class="qr" alt="工作地点二维码 ' + h(value) + '" src="' + canvas.toDataURL("image/png") + '">';
}
