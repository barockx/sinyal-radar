// Data contoh untuk mencoba radar di browser: buka index.html?demo
const SAMPLE = [
  ['BLE:A1', 'iPhone Budi', 'Perangkat Apple (iPhone/iPad/Mac)', 'PHONE', 'BLE', -52],
  ['BLE:A2', 'Galaxy Buds2', 'Audio (earphone/speaker)', 'AUDIO', 'BLE', -60],
  ['BLE:A3', null, 'Pelacak Apple Find My (AirTag/sejenis)', 'TRACKER', 'BLE', -71, { trk: true }],
  ['BLE:A4', 'Mi Smart Band 8', 'Jam / gelang pintar', 'WATCH', 'BLE', -66],
  ['BT:B1', 'LAPTOP-KANTOR', 'Komputer / laptop', 'COMPUTER', 'BT', -74],
  ['BLE:A5', '[TV] Samsung 7 Series', 'Televisi', 'TV', 'BLE', -79],
  ['WIFI:C1', 'IndiHome-Rumah', 'Router / access point', 'ROUTER', 'WIFI', -48],
  ['WIFI:C2', 'MV1234567', 'Kamera Wi-Fi (kemungkinan)', 'CAMERA', 'WIFI', -63, { sus: true }],
  ['WIFI:C3', 'AndroidAP_5521', 'Hotspot ponsel', 'HOTSPOT', 'WIFI', -82],
  ['BLE:A6', 'MX Keys', 'Keyboard / mouse', 'PERIPHERAL', 'BLE', -86],
  ['WIFI:C4', 'ESP_3A91F0', 'Perangkat IoT / modul rakitan', 'IOT', 'WIFI', -77, { sus: true }],
  ['BLE:A7', 'OBDII', 'Perangkat kendaraan (OBD)', 'CAR', 'BLE', -90],
  ['BLE:A8', 'Omron BP', 'Alat kesehatan', 'HEALTH', 'BLE', -84],
  ['BLE:A9', null, 'Beacon (iBeacon)', 'BEACON', 'BLE', -93],
  ['BLE:AA', null, 'Perangkat Bluetooth LE', 'BLUETOOTH', 'BLE', -88],
  ['WIFI:C5', 'DIRECT-HP-LaserJet', 'Wi-Fi Direct (printer/TV/ponsel)', 'PRINTER', 'WIFI', -80],
  ['LAN:192.168.1.1', null, 'Router (gerbang jaringan)', 'ROUTER', 'LAN', null],
  ['LAN:192.168.1.23', null, 'Kamera IP / DVR (kemungkinan)', 'CAMERA', 'LAN', null, { sus: true }],
  ['LAN:192.168.1.40', 'android-tv', 'Chromecast / Smart TV', 'TV', 'LAN', null],
  ['LAN:192.168.1.55', null, 'Perangkat aktif (sering ponsel/laptop)', 'NETWORK', 'LAN', null],
];

function dist(rssi, type) {
  if (rssi == null) return null;
  if (type === 'WIFI') return Math.pow(10, (27.55 - 20 * Math.log10(2437) + Math.abs(rssi)) / 20);
  return Math.pow(10, (-59 - rssi) / 25);
}

function manySample(n) {
  const kinds = SAMPLE.filter((x) => x[4] !== 'LAN');
  const out = [];
  for (let i = 0; i < n; i++) {
    const b = kinds[i % kinds.length];
    out.push([`${b[4]}:X${i}`, b[1] ? `${b[1]} ${i}` : null, b[2], b[3], b[4], -55 - ((i * 37) % 45), b[6]]);
  }
  return out.concat(SAMPLE.filter((x) => x[4] === 'LAN'));
}

export function startDemo(update) {
  let tick = 0;
  const base = location.search.includes('demo=many') ? manySample(180) : SAMPLE;
  const push = () => {
    tick++;
    const devices = base.map(([key, name, cat, kind, type, rssi, extra]) => {
      const r = rssi == null ? null : Math.round(rssi + Math.sin(tick * 0.7 + key.length) * 3);
      return {
        key, name, cat, kind, type,
        typeLabel: { BLE: 'Bluetooth LE', BT: 'Bluetooth', WIFI: 'Wi-Fi', LAN: 'Jaringan lokal' }[type],
        addr: key.split(':').slice(1).join(':'), vendor: null, det: null,
        rssi: r, dist: dist(r, type), age: 1, sus: false, trk: false, fol: false, ...(extra || {}),
      };
    });
    update({ scanning: true, devices });
  };
  push();
  setInterval(push, 1000);
}
