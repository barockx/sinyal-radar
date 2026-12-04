// Sinyal Radar — tampilan radar 3D (three.js).
// Data perangkat dikirim dari aplikasi Android lewat window.SR.update({...}).
import * as THREE from 'three';
import { OrbitControls } from './lib/OrbitControls.js';
import { RoundedBoxGeometry } from './lib/RoundedBoxGeometry.js';

// ---------------------------------------------------------------- konstanta
const R = 10;                 // jari-jari radar (satuan dunia)
const MAX_M = 50;             // jarak (meter) di tepi radar
const RINGS = [1, 3, 10, 30]; // cincin jarak (meter)
const LAN_R = R * 1.24;       // orbit perangkat jaringan lokal (tanpa jarak)
const TAU = Math.PI * 2;
const HOME_DIR = new THREE.Vector3(0, 0.86, 0.51).normalize();
const HOME_POS = HOME_DIR.clone().multiplyScalar(26);
const radiusFor = (m) => THREE.MathUtils.clamp(R * Math.log(1 + m) / Math.log(1 + MAX_M), 1.45, R);

const KINDS = {
  PHONE:      { label: 'Ponsel',         emoji: '📱', color: 0x4fc3f7 },
  COMPUTER:   { label: 'Komputer',       emoji: '💻', color: 0x7c8cff },
  AUDIO:      { label: 'Audio',          emoji: '🎧', color: 0xce7bff },
  WATCH:      { label: 'Jam pintar',     emoji: '⌚', color: 0x4dd0e1 },
  TV:         { label: 'TV',             emoji: '📺', color: 0x9f7aea },
  ROUTER:     { label: 'Router / AP',    emoji: '📡', color: 0x69f0ae },
  HOTSPOT:    { label: 'Hotspot',        emoji: '📶', color: 0xc6ff00 },
  CAMERA:     { label: 'Kamera',         emoji: '📷', color: 0xffa726 },
  TRACKER:    { label: 'Pelacak',        emoji: '🏷️', color: 0xff5252 },
  PRINTER:    { label: 'Printer',        emoji: '🖨️', color: 0xb0bec5 },
  PERIPHERAL: { label: 'Keyboard/mouse', emoji: '⌨️', color: 0xd7ccc8 },
  IOT:        { label: 'IoT',            emoji: '🔌', color: 0xffd54f },
  CAR:        { label: 'Kendaraan',      emoji: '🚗', color: 0x64b5f6 },
  HEALTH:     { label: 'Kesehatan',      emoji: '🩺', color: 0xf06292 },
  BEACON:     { label: 'Beacon',         emoji: '📍', color: 0x4db6ac },
  BLUETOOTH:  { label: 'Bluetooth',      emoji: '🔵', color: 0x448aff },
  NETWORK:    { label: 'Jaringan',       emoji: '🌐', color: 0xe1a6f0 },
};
const kindOf = (k) => (KINDS[k] ? k : 'BLUETOOTH');
const css = (hex) => '#' + hex.toString(16).padStart(6, '0');

// ---------------------------------------------------------------- renderer
const canvas = document.getElementById('c');
let renderer;
try {
  renderer = new THREE.WebGLRenderer({ canvas, antialias: true, powerPreference: 'high-performance' });
} catch (e) {
  document.getElementById('err').style.display = 'grid';
  throw e;
}
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
renderer.setClearColor(0x050a14, 1);
renderer.outputColorSpace = THREE.SRGBColorSpace;

const scene = new THREE.Scene();
scene.fog = new THREE.Fog(0x050a14, 34, 80);

const camera = new THREE.PerspectiveCamera(50, 1, 0.1, 400);
camera.position.copy(HOME_POS);

const controls = new OrbitControls(camera, canvas);
controls.enableDamping = true;
controls.dampingFactor = 0.08;
controls.enablePan = false;
controls.minDistance = 3;
controls.maxDistance = 46;
controls.maxPolarAngle = Math.PI * 0.46;
controls.rotateSpeed = 0.7;
controls.zoomSpeed = 1.15;
controls.touches = { ONE: THREE.TOUCH.ROTATE, TWO: THREE.TOUCH.DOLLY_ROTATE };
controls.target.set(0, 0, 0);
let HOME_DIST = HOME_POS.length();

scene.add(new THREE.HemisphereLight(0xbfe6ff, 0x101a30, 2.2));
const sun = new THREE.DirectionalLight(0xffffff, 2.4);
sun.position.set(6, 14, 9);
scene.add(sun);
const rim = new THREE.DirectionalLight(0x4fc3f7, 1.4);
rim.position.set(-8, 5, -10);
scene.add(rim);

// ---------------------------------------------------------------- lantai radar
const ringFracs = RINGS.map((m) => radiusFor(m) / R);
const groundMat = new THREE.ShaderMaterial({
  transparent: true,
  depthWrite: false,
  uniforms: {
    uSweep: { value: 0 },
    uScan: { value: 0 },
    uColor: { value: new THREE.Color(0x4fc3f7) },
    uRings: { value: new THREE.Vector4(...ringFracs) },
    uTime: { value: 0 },
  },
  vertexShader: /* glsl */`
    varying vec2 vP;
    void main() {
      vP = position.xy;
      gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
    }`,
  fragmentShader: /* glsl */`
    varying vec2 vP;
    uniform float uSweep, uScan, uTime;
    uniform vec3 uColor;
    uniform vec4 uRings;
    float line(float v, float w) { return 1.0 - smoothstep(0.0, w, abs(v)); }
    void main() {
      float r = length(vP) / ${R.toFixed(1)};
      if (r > 1.07) discard;
      float a = atan(vP.y, vP.x);
      float w = max(fwidth(r) * 1.4, 0.0015);

      float d = mod(uSweep - a, 6.2831853);
      float trail = exp(-d * 2.4) * uScan;
      float edge = exp(-d * 70.0) * uScan;

      float rings = line(r - uRings.x, w) + line(r - uRings.y, w) + line(r - uRings.z, w) + line(r - uRings.w, w);
      float outer = line(r - 1.0, w * 2.5);
      float fr = fract(r * 20.0);
      float minor = line(min(fr, 1.0 - fr) / 20.0, w) * 0.10;
      float sp = abs(sin(a * 6.0)) * r;
      float spokes = line(sp, w * 1.2) * step(0.08, r) * 0.22;

      vec3 base = vec3(0.015, 0.035, 0.075) + uColor * 0.06 * (1.0 - r);
      vec3 col = base
        + uColor * (rings * 0.65 + outer * 1.1 + spokes + minor)
        + uColor * trail * (0.28 + 0.25 * (1.0 - r))
        + vec3(0.75, 0.95, 1.0) * edge * 0.9 * step(r, 1.0);
      float alpha = 1.0 - smoothstep(1.0, 1.07, r);
      gl_FragColor = vec4(col, 0.96 * alpha);
    }`,
});
const ground = new THREE.Mesh(new THREE.CircleGeometry(R * 1.07, 180), groundMat);
ground.rotation.x = -Math.PI / 2;
scene.add(ground);

// dinding hologram di tepi radar
const wallMat = new THREE.ShaderMaterial({
  transparent: true, depthWrite: false, side: THREE.DoubleSide, blending: THREE.AdditiveBlending,
  uniforms: { uColor: { value: new THREE.Color(0x4fc3f7) }, uTime: { value: 0 } },
  vertexShader: `varying vec2 vUv; void main(){ vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position,1.0); }`,
  fragmentShader: `
    varying vec2 vUv; uniform vec3 uColor; uniform float uTime;
    void main(){
      float a = pow(1.0 - vUv.y, 2.2) * 0.45;
      float scan = smoothstep(0.0, 0.02, abs(fract(vUv.y * 3.0 - uTime * 0.25) - 0.5) - 0.47) ;
      gl_FragColor = vec4(uColor * (a + (1.0 - scan) * 0.08 * (1.0 - vUv.y)), 1.0);
    }`,
});
const wall = new THREE.Mesh(new THREE.CylinderGeometry(R, R, 1.1, 160, 1, true), wallMat);
wall.position.y = 0.55;
scene.add(wall);

// orbit jaringan lokal
const lanOrbit = new THREE.Mesh(
  new THREE.RingGeometry(LAN_R - 0.03, LAN_R + 0.03, 200),
  new THREE.MeshBasicMaterial({ color: 0xe1a6f0, transparent: true, opacity: 0.35, side: THREE.DoubleSide, depthWrite: false }),
);
lanOrbit.rotation.x = -Math.PI / 2;
lanOrbit.position.y = 0.01;
lanOrbit.visible = false;
scene.add(lanOrbit);

// kipas sapuan vertikal
const fanMat = new THREE.ShaderMaterial({
  transparent: true, depthWrite: false, side: THREE.DoubleSide, blending: THREE.AdditiveBlending,
  uniforms: { uColor: { value: new THREE.Color(0x4fc3f7) }, uOpacity: { value: 0 } },
  vertexShader: `varying vec2 vUv; void main(){ vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position,1.0); }`,
  fragmentShader: `varying vec2 vUv; uniform vec3 uColor; uniform float uOpacity;
    void main(){ float a = pow(1.0 - vUv.y, 3.0) * (0.25 + 0.75 * vUv.x) * 0.55 * uOpacity; gl_FragColor = vec4(uColor * a, 1.0); }`,
});
const fanGeo = new THREE.PlaneGeometry(R, 1.6);
fanGeo.translate(R / 2, 0.8, 0);
const fan = new THREE.Mesh(fanGeo, fanMat);
scene.add(fan);

// label jarak cincin
function textSprite(text, color, size = 0.55) {
  const c = document.createElement('canvas');
  c.width = 128; c.height = 48;
  const x = c.getContext('2d');
  x.font = '600 30px Roboto, sans-serif';
  x.textAlign = 'center'; x.textBaseline = 'middle';
  x.fillStyle = color;
  x.fillText(text, 64, 26);
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  const s = new THREE.Sprite(new THREE.SpriteMaterial({ map: tex, transparent: true, depthWrite: false, opacity: 0.85 }));
  s.scale.set(size * 2.67, size, 1);
  return s;
}
const ringLabels = [];
RINGS.forEach((m) => {
  const rr = radiusFor(m);
  const a = -0.42;
  const s = textSprite(`${m} m`, '#7fd3ff');
  s.position.set(Math.cos(a) * rr, 0.25, -Math.sin(a) * rr);
  ringLabels.push(s);
  scene.add(s);
});
const lanLabel = textSprite('Wi-Fi lokal', '#e1a6f0', 0.5);
lanLabel.position.set(Math.cos(-0.42) * LAN_R, 0.3, -Math.sin(-0.42) * LAN_R);
lanLabel.visible = false;
scene.add(lanLabel);

// penanda pengguna di tengah
const me = new THREE.Group();
{
  const pin = new THREE.Mesh(new THREE.ConeGeometry(0.28, 0.7, 4), new THREE.MeshStandardMaterial({
    color: 0xffffff, emissive: 0x4fc3f7, emissiveIntensity: 0.9, metalness: 0.2, roughness: 0.3,
  }));
  pin.rotation.x = Math.PI;
  pin.position.y = 0.75;
  me.add(pin);
  me.userData.pin = pin;
  const base = new THREE.Mesh(new THREE.RingGeometry(0.25, 0.42, 48), new THREE.MeshBasicMaterial({
    color: 0x4fc3f7, transparent: true, opacity: 0.9, side: THREE.DoubleSide, depthWrite: false,
  }));
  base.rotation.x = -Math.PI / 2; base.position.y = 0.02;
  me.add(base);
  const wave = new THREE.Mesh(new THREE.RingGeometry(0.4, 0.48, 64), new THREE.MeshBasicMaterial({
    color: 0x4fc3f7, transparent: true, opacity: 0.6, side: THREE.DoubleSide, depthWrite: false, blending: THREE.AdditiveBlending,
  }));
  wave.rotation.x = -Math.PI / 2; wave.position.y = 0.03;
  me.add(wave);
  me.userData.wave = wave;
  const lbl = textSprite('ANDA', '#ffffff', 0.42);
  lbl.position.y = 1.45;
  me.add(lbl);
}
scene.add(me);

// bintang latar
{
  const n = 600, pos = new Float32Array(n * 3);
  for (let i = 0; i < n; i++) {
    const r = 70 + Math.random() * 60, th = Math.random() * TAU, ph = Math.random() * Math.PI * 0.48;
    pos[i * 3] = r * Math.sin(ph) * Math.cos(th);
    pos[i * 3 + 1] = r * Math.cos(ph) * 0.8 + 5;
    pos[i * 3 + 2] = r * Math.sin(ph) * Math.sin(th);
  }
  const g = new THREE.BufferGeometry();
  g.setAttribute('position', new THREE.BufferAttribute(pos, 3));
  scene.add(new THREE.Points(g, new THREE.PointsMaterial({ color: 0x8fb8ff, size: 0.35, transparent: true, opacity: 0.6, fog: false })));
}

// ---------------------------------------------------------------- tekstur layar
function canvasTex(w, h, draw) {
  const c = document.createElement('canvas');
  c.width = w; c.height = h;
  draw(c.getContext('2d'), w, h);
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  return t;
}
function rr(x, X, Y, W, H, r) {
  x.beginPath();
  x.moveTo(X + r, Y); x.arcTo(X + W, Y, X + W, Y + H, r); x.arcTo(X + W, Y + H, X, Y + H, r);
  x.arcTo(X, Y + H, X, Y, r); x.arcTo(X, Y, X + W, Y, r); x.closePath();
}
const TEX = {
  phone: canvasTex(128, 256, (x, w, h) => {
    const g = x.createLinearGradient(0, 0, 0, h); g.addColorStop(0, '#ffffff'); g.addColorStop(1, '#5a6a80');
    x.fillStyle = g; x.fillRect(0, 0, w, h);
    x.fillStyle = 'rgba(0,0,0,.35)'; x.fillRect(0, 0, w, 16);
    for (let r = 0; r < 5; r++) for (let c = 0; c < 4; c++) {
      x.fillStyle = `rgba(255,255,255,${0.55 + ((r + c) % 3) * 0.15})`;
      rr(x, 10 + c * 29, 30 + r * 40, 21, 21, 6); x.fill();
    }
    x.fillStyle = 'rgba(255,255,255,.7)'; rr(x, 40, h - 14, 48, 5, 3); x.fill();
  }),
  laptop: canvasTex(256, 160, (x, w, h) => {
    const g = x.createLinearGradient(0, 0, w, h); g.addColorStop(0, '#ffffff'); g.addColorStop(1, '#46546b');
    x.fillStyle = g; x.fillRect(0, 0, w, h);
    x.fillStyle = 'rgba(0,0,0,.3)'; x.fillRect(0, h - 16, w, 16);
    x.fillStyle = 'rgba(255,255,255,.85)'; rr(x, 20, 18, 120, 80, 6); x.fill();
    x.fillStyle = 'rgba(255,255,255,.55)'; rr(x, 110, 50, 120, 80, 6); x.fill();
    x.fillStyle = 'rgba(0,0,0,.25)';
    for (let i = 0; i < 5; i++) x.fillRect(122, 64 + i * 12, 70 + (i % 2) * 20, 5);
  }),
  tv: canvasTex(256, 144, (x, w, h) => {
    const g = x.createLinearGradient(0, 0, 0, h); g.addColorStop(0, '#ffffff'); g.addColorStop(1, '#5d6b85');
    x.fillStyle = g; x.fillRect(0, 0, w, h);
    x.fillStyle = 'rgba(255,255,255,.95)'; x.beginPath(); x.arc(190, 40, 18, 0, TAU); x.fill();
    x.fillStyle = 'rgba(0,0,0,.35)';
    x.beginPath(); x.moveTo(0, h); x.lineTo(70, 60); x.lineTo(120, 110); x.lineTo(170, 70); x.lineTo(w, h); x.fill();
  }),
  watch: canvasTex(128, 128, (x, w) => {
    x.fillStyle = '#2b3446'; x.fillRect(0, 0, w, w);
    x.strokeStyle = '#ffffff'; x.lineWidth = 8; x.lineCap = 'round';
    x.beginPath(); x.arc(64, 64, 42, -Math.PI / 2, Math.PI * 0.9); x.stroke();
    x.lineWidth = 6;
    x.beginPath(); x.moveTo(64, 64); x.lineTo(64, 36); x.moveTo(64, 64); x.lineTo(84, 72); x.stroke();
  }),
};

// ---------------------------------------------------------------- model 3D per jenis
const shell = (color, k = 0.28) => new THREE.MeshStandardMaterial({
  color: new THREE.Color(0x202a3c).lerp(color, k), metalness: 0.55, roughness: 0.32,
  emissive: color, emissiveIntensity: 0.12,
});
const lit = (color, opts = {}) => new THREE.MeshStandardMaterial({
  color, metalness: 0.3, roughness: 0.35, emissive: color, emissiveIntensity: 0.35, ...opts,
});
const glowMat = (color) => new THREE.MeshBasicMaterial({ color });
const screenMat = (color, map) => new THREE.MeshBasicMaterial({ color: color.clone().lerp(new THREE.Color(0xffffff), 0.25), map });
const M = (geo, mat, x = 0, y = 0, z = 0) => { const m = new THREE.Mesh(geo, mat); m.position.set(x, y, z); return m; };

function phoneModel(c) {
  const g = new THREE.Group();
  g.add(M(new RoundedBoxGeometry(0.52, 1.0, 0.09, 4, 0.08), shell(c)));
  g.add(M(new THREE.PlaneGeometry(0.44, 0.86), screenMat(c, TEX.phone), 0, 0, 0.047));
  const cam = M(new RoundedBoxGeometry(0.2, 0.2, 0.04, 2, 0.05), shell(c, 0.1), -0.1, 0.32, -0.06);
  g.add(cam);
  g.add(M(new THREE.CylinderGeometry(0.045, 0.045, 0.03, 20).rotateX(Math.PI / 2), glowMat(new THREE.Color(0x0a0f18)), -0.1, 0.32, -0.085));
  return g;
}

const BUILDERS = {
  PHONE: phoneModel,

  COMPUTER(c) {
    const g = new THREE.Group();
    g.add(M(new RoundedBoxGeometry(1.2, 0.06, 0.8, 2, 0.025), shell(c, 0.35)));
    g.add(M(new THREE.PlaneGeometry(1.0, 0.42).rotateX(-Math.PI / 2), glowMat(new THREE.Color(0x111827)), 0, 0.031, -0.08));
    g.add(M(new THREE.PlaneGeometry(0.36, 0.2).rotateX(-Math.PI / 2), glowMat(c.clone().multiplyScalar(0.35)), 0, 0.031, 0.26));
    const hinge = new THREE.Group();
    hinge.position.set(0, 0.03, -0.39);
    hinge.rotation.x = -0.28;
    hinge.add(M(new RoundedBoxGeometry(1.2, 0.76, 0.045, 2, 0.025), shell(c, 0.35), 0, 0.38, 0));
    hinge.add(M(new THREE.PlaneGeometry(1.1, 0.66), screenMat(c, TEX.laptop), 0, 0.38, 0.024));
    g.add(hinge);
    return g;
  },

  AUDIO(c) {
    const g = new THREE.Group();
    g.add(M(new THREE.TorusGeometry(0.42, 0.05, 14, 48, Math.PI), lit(c), 0, 0.05, 0));
    for (const s of [-1, 1]) {
      const cup = M(new THREE.CylinderGeometry(0.19, 0.19, 0.16, 32).rotateZ(Math.PI / 2), shell(c, 0.45), s * 0.42, -0.06, 0);
      g.add(cup);
      g.add(M(new THREE.TorusGeometry(0.14, 0.045, 12, 32).rotateY(Math.PI / 2), lit(new THREE.Color(0x2a2f3d), { emissiveIntensity: 0 }), s * 0.33, -0.06, 0));
      g.add(M(new THREE.CircleGeometry(0.1, 24).rotateY(s * Math.PI / 2), glowMat(c), s * 0.505, -0.06, 0));
    }
    return g;
  },

  WATCH(c) {
    const g = new THREE.Group();
    g.add(M(new RoundedBoxGeometry(0.48, 0.56, 0.13, 4, 0.09), shell(c, 0.4)));
    g.add(M(new THREE.PlaneGeometry(0.38, 0.46), screenMat(c, TEX.watch), 0, 0, 0.066));
    g.add(M(new RoundedBoxGeometry(0.32, 0.42, 0.05, 2, 0.02), lit(c.clone().multiplyScalar(0.45), { emissiveIntensity: 0.1 }), 0, 0.46, -0.02));
    g.add(M(new RoundedBoxGeometry(0.32, 0.42, 0.05, 2, 0.02), lit(c.clone().multiplyScalar(0.45), { emissiveIntensity: 0.1 }), 0, -0.46, -0.02));
    g.add(M(new THREE.CylinderGeometry(0.04, 0.04, 0.06, 16).rotateZ(Math.PI / 2), lit(c), 0.27, 0.08, 0));
    return g;
  },

  TV(c) {
    const g = new THREE.Group();
    g.add(M(new RoundedBoxGeometry(1.5, 0.88, 0.06, 2, 0.03), shell(c, 0.2)));
    g.add(M(new THREE.PlaneGeometry(1.42, 0.8), screenMat(c, TEX.tv), 0, 0, 0.031));
    g.add(M(new THREE.CylinderGeometry(0.045, 0.06, 0.28, 16), shell(c, 0.3), 0, -0.57, -0.02));
    g.add(M(new RoundedBoxGeometry(0.66, 0.04, 0.3, 2, 0.015), shell(c, 0.3), 0, -0.71, -0.02));
    return g;
  },

  ROUTER(c) {
    const g = new THREE.Group();
    g.add(M(new RoundedBoxGeometry(1.0, 0.22, 0.62, 3, 0.07), shell(c, 0.25)));
    [-0.34, 0, 0.34].forEach((x, i) => {
      const ant = new THREE.Group();
      ant.position.set(x, 0.1, -0.26);
      ant.rotation.z = (i - 1) * -0.28;
      ant.add(M(new THREE.CylinderGeometry(0.03, 0.04, 0.72, 12), shell(c, 0.25), 0, 0.36, 0));
      ant.add(M(new THREE.SphereGeometry(0.05, 12, 8), glowMat(c), 0, 0.74, 0));
      g.add(ant);
    });
    for (let i = 0; i < 5; i++) g.add(M(new THREE.SphereGeometry(0.028, 10, 8), glowMat(c), -0.3 + i * 0.15, 0.0, 0.315));
    return g;
  },

  HOTSPOT(c) {
    const g = phoneModel(c);
    g.scale.setScalar(0.82);
    const wrap = new THREE.Group();
    wrap.add(g);
    [0.22, 0.36, 0.5].forEach((r, i) => {
      const arc = M(new THREE.TorusGeometry(r, 0.035, 8, 28, Math.PI / 2), glowMat(c), 0, 0.42, 0);
      arc.rotation.z = Math.PI / 4;
      arc.userData.blink = i;
      wrap.add(arc);
    });
    return wrap;
  },

  CAMERA(c) {
    const g = new THREE.Group();
    const head = new THREE.Group();
    head.rotation.x = 0.22;
    head.add(M(new RoundedBoxGeometry(0.4, 0.36, 0.8, 4, 0.12), lit(new THREE.Color(0xeef2f7), { emissive: c, emissiveIntensity: 0.12, metalness: 0.2 })));
    head.add(M(new RoundedBoxGeometry(0.48, 0.05, 0.92, 2, 0.02), shell(c, 0.5), 0, 0.2, 0.04));
    head.add(M(new THREE.CylinderGeometry(0.15, 0.15, 0.04, 32).rotateX(Math.PI / 2), glowMat(new THREE.Color(0x05070c)), 0, 0, 0.41));
    head.add(M(new THREE.TorusGeometry(0.15, 0.02, 10, 32), glowMat(c), 0, 0, 0.42));
    head.add(M(new THREE.SphereGeometry(0.07, 20, 12), lit(new THREE.Color(0x1a2a50), { emissive: 0x3060ff, emissiveIntensity: 0.6, metalness: 0.9, roughness: 0.05 }), 0, 0, 0.42));
    const rec = M(new THREE.SphereGeometry(0.03, 10, 8), glowMat(new THREE.Color(0xff1744)), 0.13, 0.11, 0.41);
    rec.userData.rec = true;
    head.add(rec);
    g.add(head);
    g.add(M(new THREE.CylinderGeometry(0.05, 0.05, 0.36, 12), shell(c, 0.3), 0, -0.3, -0.18));
    g.add(M(new RoundedBoxGeometry(0.34, 0.06, 0.34, 2, 0.02), shell(c, 0.3), 0, -0.48, -0.18));
    return g;
  },

  TRACKER(c) {
    const g = new THREE.Group();
    const disc = new THREE.Group();
    disc.rotation.x = 1.0;
    disc.add(M(new THREE.CylinderGeometry(0.4, 0.4, 0.12, 48), lit(new THREE.Color(0xf4f7fb), { emissive: c, emissiveIntensity: 0.18, metalness: 0.15, roughness: 0.25 })));
    disc.add(M(new THREE.CylinderGeometry(0.33, 0.33, 0.125, 48), lit(new THREE.Color(0xdfe6ee), { metalness: 0.9, roughness: 0.15, emissiveIntensity: 0.05 }), 0, -0.002, 0));
    disc.add(M(new THREE.TorusGeometry(0.4, 0.025, 10, 48).rotateX(Math.PI / 2), glowMat(c)));
    disc.add(M(new THREE.CircleGeometry(0.09, 24).rotateX(-Math.PI / 2), glowMat(c), 0, 0.064, 0));
    g.add(disc);
    const halo = M(new THREE.SphereGeometry(0.62, 28, 18), new THREE.MeshBasicMaterial({
      color: c, transparent: true, opacity: 0.18, blending: THREE.AdditiveBlending, depthWrite: false,
    }));
    halo.userData.halo = true;
    g.add(halo);
    return g;
  },

  PRINTER(c) {
    const g = new THREE.Group();
    g.add(M(new RoundedBoxGeometry(1.0, 0.44, 0.7, 3, 0.06), shell(c, 0.35)));
    const paper = M(new THREE.BoxGeometry(0.62, 0.5, 0.012), lit(new THREE.Color(0xffffff), { emissiveIntensity: 0.2 }), 0, 0.42, -0.24);
    paper.rotation.x = -0.35;
    g.add(paper);
    g.add(M(new THREE.BoxGeometry(0.7, 0.02, 0.3), shell(c, 0.2), 0, -0.08, 0.48));
    g.add(M(new THREE.BoxGeometry(0.56, 0.012, 0.26), lit(new THREE.Color(0xffffff), { emissiveIntensity: 0.2 }), 0, -0.06, 0.46));
    g.add(M(new THREE.PlaneGeometry(0.5, 0.06), glowMat(c), 0, 0.12, 0.351));
    return g;
  },

  PERIPHERAL(c) {
    const g = new THREE.Group();
    g.add(M(new RoundedBoxGeometry(1.15, 0.07, 0.44, 2, 0.03), shell(c, 0.3)));
    const keys = new THREE.InstancedMesh(new RoundedBoxGeometry(0.075, 0.04, 0.075, 1, 0.015), lit(c, { emissiveIntensity: 0.25 }), 33);
    const m4 = new THREE.Matrix4();
    let i = 0;
    for (let r = 0; r < 3; r++) for (let k = 0; k < 11; k++) {
      m4.makeTranslation(-0.47 + k * 0.094, 0.05, -0.12 + r * 0.115);
      keys.setMatrixAt(i++, m4);
    }
    g.add(keys);
    const mouse = M(new THREE.SphereGeometry(0.12, 24, 16), shell(c, 0.4), 0.78, 0.03, 0.06);
    mouse.scale.set(0.85, 0.5, 1.3);
    g.add(mouse);
    return g;
  },

  IOT(c) {
    const g = new THREE.Group();
    g.add(M(new RoundedBoxGeometry(0.66, 0.1, 0.66, 2, 0.02), lit(new THREE.Color(0x151b26), { emissiveIntensity: 0, metalness: 0.4 })));
    const pins = new THREE.InstancedMesh(new THREE.BoxGeometry(0.05, 0.03, 0.12), lit(new THREE.Color(0xc0c8d4), { emissiveIntensity: 0.05, metalness: 0.95, roughness: 0.2 }), 24);
    const m4 = new THREE.Matrix4(), q = new THREE.Quaternion(), s = new THREE.Vector3(1, 1, 1);
    let i = 0;
    for (let side = 0; side < 4; side++) for (let k = 0; k < 6; k++) {
      const off = -0.25 + k * 0.1;
      const ang = side * Math.PI / 2;
      q.setFromAxisAngle(new THREE.Vector3(0, 1, 0), ang);
      const p = new THREE.Vector3(off, -0.02, 0.38).applyQuaternion(q);
      m4.compose(p, q, s);
      pins.setMatrixAt(i++, m4);
    }
    g.add(pins);
    g.add(M(new THREE.PlaneGeometry(0.3, 0.3).rotateX(-Math.PI / 2), glowMat(c.clone().multiplyScalar(0.55)), 0, 0.052, 0));
    g.add(M(new THREE.CircleGeometry(0.05, 20).rotateX(-Math.PI / 2), glowMat(c), 0.2, 0.053, 0.2));
    return g;
  },

  CAR(c) {
    const g = new THREE.Group();
    g.add(M(new RoundedBoxGeometry(1.2, 0.3, 0.56, 3, 0.1), lit(c, { emissiveIntensity: 0.2, metalness: 0.6, roughness: 0.25 })));
    g.add(M(new RoundedBoxGeometry(0.66, 0.26, 0.5, 3, 0.1), lit(new THREE.Color(0x0e1626), { emissive: c, emissiveIntensity: 0.15, metalness: 0.9, roughness: 0.1 }), -0.06, 0.25, 0));
    for (const x of [-0.38, 0.38]) for (const z of [-0.28, 0.28]) {
      g.add(M(new THREE.CylinderGeometry(0.13, 0.13, 0.09, 20).rotateX(Math.PI / 2), lit(new THREE.Color(0x111111), { emissiveIntensity: 0 }), x, -0.15, z));
    }
    for (const z of [-0.18, 0.18]) g.add(M(new THREE.SphereGeometry(0.045, 10, 8), glowMat(new THREE.Color(0xfffde7)), 0.6, 0.02, z));
    return g;
  },

  HEALTH(c) {
    const s = new THREE.Shape();
    s.moveTo(5, 5); s.bezierCurveTo(5, 5, 4, 0, 0, 0); s.bezierCurveTo(-6, 0, -6, 7, -6, 7);
    s.bezierCurveTo(-6, 11, -3, 15.4, 5, 19); s.bezierCurveTo(12, 15.4, 16, 11, 16, 7);
    s.bezierCurveTo(16, 7, 16, 0, 10, 0); s.bezierCurveTo(7, 0, 5, 5, 5, 5);
    const geo = new THREE.ExtrudeGeometry(s, { depth: 4, bevelEnabled: true, bevelThickness: 1.2, bevelSize: 1, bevelSegments: 4 });
    geo.center();
    geo.scale(0.045, -0.045, 0.045);
    const g = new THREE.Group();
    g.add(M(geo, lit(c, { emissiveIntensity: 0.4 })));
    return g;
  },

  BEACON(c) {
    const g = new THREE.Group();
    g.add(M(new THREE.SphereGeometry(0.3, 32, 20), lit(c), 0, 0.2, 0));
    g.add(M(new THREE.ConeGeometry(0.26, 0.55, 32).rotateX(Math.PI), lit(c), 0, -0.2, 0));
    g.add(M(new THREE.SphereGeometry(0.12, 20, 12), glowMat(new THREE.Color(0xffffff)), 0, 0.22, 0.2));
    return g;
  },

  BLUETOOTH(c) {
    const g = new THREE.Group();
    const pill = M(new THREE.CapsuleGeometry(0.3, 0.34, 8, 24), lit(c, { emissiveIntensity: 0.35 }));
    pill.scale.z = 0.32;
    g.add(pill);
    const pts = [[-0.15, 0.15], [0.15, -0.15], [0, -0.3], [0, 0.3], [0.15, 0.15], [-0.15, -0.15]];
    const path = new THREE.CurvePath();
    for (let i = 0; i < pts.length - 1; i++) {
      path.add(new THREE.LineCurve3(new THREE.Vector3(pts[i][0], pts[i][1], 0), new THREE.Vector3(pts[i + 1][0], pts[i + 1][1], 0)));
    }
    const tube = new THREE.TubeGeometry(path, 80, 0.032, 8, false);
    g.add(M(tube, glowMat(new THREE.Color(0xffffff)), 0, 0, 0.1));
    g.add(M(tube, glowMat(new THREE.Color(0xffffff)), 0, 0, -0.1));
    return g;
  },

  NETWORK(c) {
    const g = new THREE.Group();
    g.add(M(new THREE.SphereGeometry(0.36, 32, 20), lit(c, { transparent: true, opacity: 0.55, emissiveIntensity: 0.3 })));
    g.add(new THREE.LineSegments(new THREE.WireframeGeometry(new THREE.SphereGeometry(0.4, 12, 8)),
      new THREE.LineBasicMaterial({ color: c, transparent: true, opacity: 0.8 })));
    const ring = M(new THREE.TorusGeometry(0.55, 0.018, 8, 64), glowMat(c));
    ring.rotation.x = 1.2;
    g.add(ring);
    return g;
  },
};

/** Membuat model untuk satu jenis perangkat, diskalakan supaya ukurannya seragam (±1 satuan). */
function buildIcon(kind, color) {
  const inner = (BUILDERS[kind] || BUILDERS.BLUETOOTH)(color);
  const box = new THREE.Box3().setFromObject(inner);
  const size = box.getSize(new THREE.Vector3());
  const center = box.getCenter(new THREE.Vector3());
  const s = 1.0 / Math.max(size.x, size.y, size.z);
  inner.scale.multiplyScalar(s);
  inner.position.sub(center.multiplyScalar(s));
  const outer = new THREE.Group();
  outer.add(inner);
  const mats = [];
  outer.traverse((o) => {
    if (o.isMesh && o.material && o.material.isMeshStandardMaterial) {
      mats.push({ m: o.material, base: o.material.emissiveIntensity });
    }
  });
  outer.userData.mats = mats;
  return outer;
}

// ---------------------------------------------------------------- perangkat
const devices = new Map();
const hitMeshes = [];
const hidden = new Set();
let selectedKey = null;
let scanning = false;
let sweep = 0;
let t = 0;
let lastPayload = { devices: [] };

const beamGeo = new THREE.CylinderGeometry(0.02, 0.02, 1, 6, 1, true);
beamGeo.translate(0, 0.5, 0);
const markerGeo = new THREE.RingGeometry(0.2, 0.3, 40);
const pulseGeo = new THREE.RingGeometry(0.26, 0.31, 48);
const hitGeo = new THREE.SphereGeometry(0.85, 10, 8);
const dotGeo = new THREE.SphereGeometry(0.13, 14, 10);
const dotMats = {};
const dotMat = (kind) => dotMats[kind] || (dotMats[kind] = new THREE.MeshBasicMaterial({ color: KINDS[kind].color }));
const FULL_MAX = 32; // jumlah maksimum model 3D lengkap (sisanya titik bercahaya) supaya tetap ringan
const warnGeo = new THREE.RingGeometry(0.55, 0.62, 48);
const selGeo = new THREE.RingGeometry(0.75, 0.82, 6);

function hashAngle(key) {
  let h = 2166136261;
  for (let i = 0; i < key.length; i++) { h ^= key.charCodeAt(i); h = Math.imul(h, 16777619); }
  return ((h >>> 0) % 36000) / 36000 * TAU;
}

function makeLabel() {
  const c = document.createElement('canvas');
  c.width = 384; c.height = 120;
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.minFilter = THREE.LinearFilter;
  const sp = new THREE.Sprite(new THREE.SpriteMaterial({ map: tex, transparent: true, depthTest: false, depthWrite: false }));
  sp.renderOrder = 20;
  sp.userData = { c, tex, key: '' };
  return sp;
}

function fitText(x, s, max) {
  if (x.measureText(s).width <= max) return s;
  while (s.length > 1 && x.measureText(s + '…').width > max) s = s.slice(0, -1);
  return s + '…';
}

function drawLabel(sp, title, sub, color, warn) {
  const k = `${title}|${sub}|${color}|${warn}`;
  if (sp.userData.key === k) return;
  sp.userData.key = k;
  const { c, tex } = sp.userData;
  const x = c.getContext('2d');
  x.clearRect(0, 0, c.width, c.height);
  rr(x, 6, 6, c.width - 12, c.height - 12, 26);
  x.fillStyle = 'rgba(6,12,26,0.82)'; x.fill();
  x.lineWidth = 4; x.strokeStyle = warn ? '#ff5252' : color; x.stroke();
  x.textAlign = 'center'; x.textBaseline = 'middle';
  x.font = '700 36px Roboto, sans-serif'; x.fillStyle = '#ffffff';
  x.fillText(fitText(x, (warn ? '⚠ ' : '') + title, c.width - 40), c.width / 2, 44);
  x.font = '500 28px Roboto, sans-serif'; x.fillStyle = color;
  x.fillText(sub, c.width / 2, 86);
  tex.needsUpdate = true;
}

function makeEntry(d) {
  const kind = kindOf(d.kind);
  const color = new THREE.Color(KINDS[kind].color);
  const g = new THREE.Group();

  const tilt = new THREE.Group();
  tilt.rotation.order = 'YXZ';
  const dot = new THREE.Mesh(dotGeo, dotMat(kind));
  tilt.add(dot);
  tilt.position.y = 1.15;
  g.add(tilt);

  const add = (mesh) => { g.add(mesh); return mesh; };
  const basic = (opacity, additive = true) => new THREE.MeshBasicMaterial({
    color, transparent: true, opacity, side: THREE.DoubleSide, depthWrite: false,
    blending: additive ? THREE.AdditiveBlending : THREE.NormalBlending,
  });
  const beam = add(new THREE.Mesh(beamGeo, basic(0.5)));
  beam.scale.y = 0.62;
  const marker = add(new THREE.Mesh(markerGeo, basic(0.9, false)));
  marker.rotation.x = -Math.PI / 2; marker.position.y = 0.02;
  const pulse = add(new THREE.Mesh(pulseGeo, basic(0.6)));
  pulse.rotation.x = -Math.PI / 2; pulse.position.y = 0.025;
  const warn = add(new THREE.Mesh(warnGeo, new THREE.MeshBasicMaterial({
    color: 0xff5252, transparent: true, opacity: 0, side: THREE.DoubleSide, depthWrite: false, blending: THREE.AdditiveBlending,
  })));
  warn.rotation.x = -Math.PI / 2; warn.position.y = 0.03;
  const sel = add(new THREE.Mesh(selGeo, new THREE.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: 0.95, side: THREE.DoubleSide, depthWrite: false })));
  sel.rotation.x = -Math.PI / 2; sel.position.y = 0.04; sel.visible = false;

  const hit = add(new THREE.Mesh(hitGeo, new THREE.MeshBasicMaterial({ visible: false })));
  hit.position.y = 0.9;
  hit.userData.key = d.key;
  hitMeshes.push(hit);

  const label = makeLabel();
  label.position.y = 2.05;
  g.add(label);

  g.scale.setScalar(0.001);
  scene.add(g);
  return {
    key: d.key, kind, color, g, icon: null, dot, tilt, beam, marker, pulse, warn, sel, hit, label,
    angle: hashAngle(d.key), ang: 0, radius: R, isLan: false, placed: false,
    appear: 0, removing: false, data: d, lanAngle: null,
  };
}

function disposeEntry(e) {
  scene.remove(e.g);
  const i = hitMeshes.indexOf(e.hit);
  if (i >= 0) hitMeshes.splice(i, 1);
  e.g.traverse((o) => {
    if (o.geometry && ![beamGeo, markerGeo, pulseGeo, hitGeo, warnGeo, selGeo, dotGeo].includes(o.geometry)) o.geometry.dispose();
    if (o.material && !Object.values(dotMats).includes(o.material)) {
      if (o.material.map && !Object.values(TEX).includes(o.material.map)) o.material.map.dispose();
      o.material.dispose();
    }
  });
  devices.delete(e.key);
  if (selectedKey === e.key) select(null);
}

function strengthOf(d) {
  return d.rssi == null ? 0.25 : THREE.MathUtils.clamp((d.rssi + 100) / 65, 0, 1);
}
function fmtDist(m) {
  if (m == null) return '—';
  if (m < 1) return '< 1 m';
  if (m < 10) return '± ' + m.toFixed(1).replace('.', ',') + ' m';
  return '± ' + Math.round(m) + ' m';
}
function fmtAge(s) {
  if (s == null) return '—';
  if (s < 2) return 'baru saja';
  if (s < 60) return s + ' dtk';
  return Math.floor(s / 60) + ' mnt';
}

function update(p) {
  lastPayload = p || { devices: [] };
  scanning = !!lastPayload.scanning;
  const list = lastPayload.devices || [];
  const seen = new Set();
  for (const d of list) {
    seen.add(d.key);
    let e = devices.get(d.key);
    if (e && e.kind !== kindOf(d.kind)) { disposeEntry(e); e = null; }
    if (!e) { e = makeEntry(d); devices.set(d.key, e); }
    e.data = d;
    e.removing = false;
  }
  for (const e of devices.values()) if (!seen.has(e.key)) e.removing = true;

  const lan = list.filter((d) => d.type === 'LAN' || d.dist == null).sort((a, b) => (a.key < b.key ? -1 : 1));
  lan.forEach((d, i) => { devices.get(d.key).lanAngle = (i / lan.length) * TAU; });
  for (const e of devices.values()) {
    const d = e.data;
    if (d.type === 'LAN' || d.dist == null) {
      e.isLan = true; e.radius = LAN_R; e.ang = e.lanAngle ?? e.angle;
    } else {
      e.isLan = false; e.radius = radiusFor(d.dist); e.ang = e.angle;
    }
  }
  lanOrbit.visible = lanLabel.visible = lan.length > 0;
  refreshHud();
  refreshPanel();
}

// ---------------------------------------------------------------- HUD
const $ = (id) => document.getElementById(id);
function refreshHud() {
  $('status').classList.toggle('on', scanning);
  $('status-text').textContent = scanning ? 'MEMINDAI' : 'BERHENTI';
  const list = lastPayload.devices || [];
  const radio = list.filter((d) => d.type !== 'LAN').length;
  const lan = list.length - radio;
  const threats = list.filter((d) => d.trk || d.sus).length;
  $('count').innerHTML = `<b>${radio}</b> sinyal` + (lan ? ` · <b>${lan}</b> di Wi-Fi` : '') +
    (threats ? ` · <b style="color:#ff8a80">${threats}</b> perlu dicek` : '');
  $('empty').style.display = list.length ? 'none' : 'block';

  const counts = {};
  list.forEach((d) => { const k = kindOf(d.kind); counts[k] = (counts[k] || 0) + 1; });
  const order = Object.keys(KINDS).filter((k) => counts[k]);
  const lg = $('legend');
  const sig = order.map((k) => k + counts[k] + (hidden.has(k) ? '0' : '1')).join(',');
  if (lg.dataset.sig === sig) return;
  lg.dataset.sig = sig;
  lg.innerHTML = '';
  order.forEach((k) => {
    const b = document.createElement('div');
    b.className = 'chip' + (hidden.has(k) ? ' off' : '');
    b.innerHTML = `<span class="sw" style="background:${css(KINDS[k].color)}"></span>${KINDS[k].emoji} ${KINDS[k].label} <b>${counts[k]}</b>`;
    b.onclick = () => { hidden.has(k) ? hidden.delete(k) : hidden.add(k); lg.dataset.sig = ''; refreshHud(); };
    lg.appendChild(b);
  });
}

function select(key) {
  selectedKey = key;
  for (const e of devices.values()) e.sel.visible = e.key === key;
  refreshPanel();
}

function refreshPanel() {
  const panel = $('panel');
  const e = selectedKey && devices.get(selectedKey);
  if (!e || e.removing) { panel.classList.add('hidden'); return; }
  const d = e.data;
  const meta = KINDS[e.kind];
  panel.classList.remove('hidden');
  $('p-icon').textContent = meta.emoji;
  $('p-icon').style.background = css(meta.color) + '33';
  $('p-name').textContent = d.name || 'Nama tidak disiarkan';
  $('p-name').style.fontStyle = d.name ? 'normal' : 'italic';
  $('p-name').style.opacity = d.name ? '1' : '0.7';
  $('p-cat').textContent = d.cat || meta.label;
  $('p-cat').style.color = css(meta.color);
  $('p-meta').textContent = [d.nsrc ? '👤 Nama dari: ' + d.nsrc : null, d.typeLabel, d.addr, d.vendor, d.det]
    .filter(Boolean).join(' · ');
  $('p-rssi').textContent = d.rssi == null ? '—' : d.rssi + ' dBm';
  $('p-dist').textContent = d.type === 'LAN' ? 'Wi-Fi sama' : fmtDist(d.dist);
  $('p-seen').textContent = fmtAge(d.age);
  $('p-warn').textContent = d.fol ? '⚠ Pelacak ini terus berada di dekat Anda.'
    : d.trk ? 'Pelacak terdeteksi. Biasanya milik orang di sekitar.'
      : d.sus ? '⚠ Perlu dicek: kemungkinan kamera atau modul tersembunyi.' : '';
  $('p-track').style.display = d.type === 'LAN' ? 'none' : '';
}

$('p-close').onclick = () => select(null);
$('p-track').onclick = () => {
  if (selectedKey && window.Android && window.Android.track) window.Android.track(selectedKey);
};
$('p-focus').onclick = () => {
  const e = selectedKey && devices.get(selectedKey);
  if (!e) return;
  const target = e.g.position.clone();
  const dir = camera.position.clone().sub(controls.target).normalize();
  flyTo(target.clone().add(dir.multiplyScalar(6)), target);
};

// ---------------------------------------------------------------- kamera & zoom
let fly = null;
function flyTo(pos, target, dur = 0.7) {
  fly = { p0: camera.position.clone(), p1: pos, t0: controls.target.clone(), t1: target, k: 0, dur };
}
function zoomBy(f) {
  const off = camera.position.clone().sub(controls.target);
  const len = THREE.MathUtils.clamp(off.length() * f, controls.minDistance, controls.maxDistance);
  flyTo(controls.target.clone().add(off.setLength(len)), controls.target.clone(), 0.35);
}
let topView = false;
$('zin').onclick = () => zoomBy(0.7);
$('zout').onclick = () => zoomBy(1.4);
$('zreset').onclick = () => { topView = false; $('zview').textContent = '2D'; flyTo(HOME_POS.clone(), new THREE.Vector3()); };
$('zview').onclick = () => {
  topView = !topView;
  $('zview').textContent = topView ? '3D' : '2D';
  const dist = camera.position.distanceTo(controls.target);
  const tgt = controls.target.clone();
  if (topView) flyTo(tgt.clone().add(new THREE.Vector3(0, dist, 0.01)), tgt);
  else flyTo(tgt.clone().add(HOME_POS.clone().setLength(dist)), tgt);
};

// ketuk perangkat (bedakan dari geser/cubit)
const ray = new THREE.Raycaster();
const ndc = new THREE.Vector2();
let tap = null;
let pointers = 0;
canvas.addEventListener('pointerdown', (ev) => {
  pointers++;
  tap = pointers === 1 ? { x: ev.clientX, y: ev.clientY, time: performance.now() } : null;
  $('hint').style.opacity = '0';
});
canvas.addEventListener('pointerup', (ev) => {
  pointers = Math.max(0, pointers - 1);
  if (!tap) return;
  const moved = Math.hypot(ev.clientX - tap.x, ev.clientY - tap.y);
  const quick = performance.now() - tap.time < 450;
  tap = null;
  if (moved > 12 || !quick) return;
  const rect = canvas.getBoundingClientRect();
  ndc.set(((ev.clientX - rect.left) / rect.width) * 2 - 1, -((ev.clientY - rect.top) / rect.height) * 2 + 1);
  ray.setFromCamera(ndc, camera);
  const hits = ray.intersectObjects(hitMeshes.filter((h) => h.parent && h.parent.visible), false);
  select(hits.length ? hits[0].object.userData.key : null);
});
canvas.addEventListener('pointercancel', () => { pointers = Math.max(0, pointers - 1); tap = null; });

// ---------------------------------------------------------------- loop animasi
let resized = false;
function resize() {
  const w = window.innerWidth, h = window.innerHeight;
  // WebView bisa dimuat sebelum tampil (ukuran 0) — tunggu sampai ukurannya nyata.
  if (!w || !h) return false;
  renderer.setSize(w, h, false);
  camera.aspect = w / h;
  camera.fov = w < h ? 56 : 46;
  camera.updateProjectionMatrix();
  // jarak kamera awal supaya seluruh radar (termasuk orbit Wi-Fi) muat di layar
  const vHalf = THREE.MathUtils.degToRad(camera.fov / 2);
  const hHalf = Math.atan(Math.tan(vHalf) * camera.aspect);
  const fit = (R * 1.1) / Math.tan(Math.min(hHalf, vHalf * 1.25));
  const camOk = Number.isFinite(camera.position.lengthSq()) && camera.position.lengthSq() > 0;
  const atHome = !camOk || camera.position.distanceTo(HOME_POS) < 0.01;
  if (!Number.isFinite(fit)) return false;
  HOME_DIST = THREE.MathUtils.clamp(fit, 15, 55);
  HOME_POS.copy(HOME_DIR).multiplyScalar(HOME_DIST);
  controls.maxDistance = HOME_DIST * 1.5;
  if (atHome || !resized) camera.position.copy(HOME_POS);
  if (!Number.isFinite(controls.target.lengthSq())) controls.target.set(0, 0, 0);
  resized = true;
  lastW = w; lastH = h;
  return true;
}
let lastW = 0, lastH = 0;
window.addEventListener('resize', resize);
if (window.ResizeObserver) new ResizeObserver(() => resize()).observe(document.documentElement);
resize();

const easeOutBack = (x) => { const c1 = 1.70158, c3 = c1 + 1; return 1 + c3 * Math.pow(x - 1, 3) + c1 * Math.pow(x - 1, 2); };
const clock = new THREE.Clock();
let scanLevel = 0;

function animate() {
  requestAnimationFrame(animate);
  const dt = Math.min(clock.getDelta(), 0.1);
  if (!resized || window.innerWidth !== lastW || window.innerHeight !== lastH) {
    if (!resize()) return;
  }
  if (!Number.isFinite(camera.position.lengthSq())) {
    camera.position.copy(HOME_POS); controls.target.set(0, 0, 0); fly = null;
  }
  t += dt;

  scanLevel += ((scanning ? 1 : 0) - scanLevel) * Math.min(1, dt * 3);
  if (scanLevel > 0.01) sweep = (sweep + dt * 2.1) % TAU;
  groundMat.uniforms.uSweep.value = sweep;
  groundMat.uniforms.uScan.value = scanLevel;
  wallMat.uniforms.uTime.value = t;
  fanMat.uniforms.uOpacity.value = scanLevel;
  fan.rotation.y = sweep;

  // penanda pengguna
  const wp = (t * 0.6) % 1;
  me.userData.wave.scale.setScalar(1 + wp * 3.5);
  me.userData.wave.material.opacity = (1 - wp) * 0.6;
  me.userData.pin.position.y = 0.75 + Math.sin(t * 2) * 0.06;
  me.userData.pin.rotation.y += dt * 1.2;

  if (fly) {
    fly.k = Math.min(1, fly.k + dt / fly.dur);
    const e = 1 - Math.pow(1 - fly.k, 3);
    camera.position.lerpVectors(fly.p0, fly.p1, e);
    controls.target.lerpVectors(fly.t0, fly.t1, e);
    if (fly.k >= 1) fly = null;
  }
  controls.update();
  const camDist = camera.position.distanceTo(controls.target);
  $('zlevel').textContent = (HOME_DIST / camDist).toFixed(1) + '×';

  // urutan sinyal terkuat untuk menentukan label yang ditampilkan
  const ranked = [...devices.values()].filter((e) => !e.removing && !e.isLan)
    .sort((a, b) => (b.data.rssi ?? -200) - (a.data.rssi ?? -200));
  const rank = new Map(ranked.map((e, i) => [e.key, i]));
  const tier = (e) => (e.key === selectedKey ? 0 : (e.data.fol || e.data.trk) ? 1 : e.data.sus ? 2 : e.isLan ? 4 : 3);
  const prioList = [...devices.values()].filter((e) => !e.removing && !hidden.has(e.kind))
    .sort((a, b) => tier(a) - tier(b) || (b.data.rssi ?? -200) - (a.data.rssi ?? -200));
  const fullSet = new Set(prioList.slice(0, FULL_MAX).map((e) => e.key));
  const labelScale = THREE.MathUtils.clamp(camDist / 20, 0.5, 2.2);
  const iconScale = THREE.MathUtils.clamp(camDist / 17, 1, 2.2);
  me.scale.setScalar(iconScale * 0.85);
  ringLabels.forEach((s) => s.scale.set(0.55 * 2.67 * labelScale, 0.55 * labelScale, 1));
  const polar = controls.getPolarAngle();
  const azim = controls.getAzimuthalAngle();
  const tiltX = -(Math.PI / 2 - polar) * 0.75 + 0.15;
  const labelCandidates = [];

  for (const e of [...devices.values()]) {
    const d = e.data;
    e.appear = THREE.MathUtils.clamp(e.appear + (e.removing ? -dt * 2.2 : dt * 2.2), 0, 1);
    if (e.removing && e.appear <= 0) { disposeEntry(e); continue; }
    e.g.visible = !hidden.has(e.kind);

    const ang = e.isLan ? e.ang + t * 0.04 : e.ang;
    const tx = Math.cos(ang) * e.radius, tz = -Math.sin(ang) * e.radius;
    if (!e.placed) { e.g.position.set(tx, 0, tz); e.placed = true; }
    const k = Math.min(1, dt * 2.5);
    e.g.position.x += (tx - e.g.position.x) * k;
    e.g.position.z += (tz - e.g.position.z) * k;
    e.g.scale.setScalar(Math.max(0.001, easeOutBack(e.appear) * (e.isLan ? 0.8 : 1)));

    const stale = (d.age ?? 0) > 8;
    const strength = strengthOf(d);
    const da = ((sweep - Math.atan2(-e.g.position.z, e.g.position.x)) % TAU + TAU) % TAU;
    const flash = e.isLan ? 0 : Math.exp(-da * 5) * scanLevel;

    const full = fullSet.has(e.key);
    e.tilt.scale.setScalar(iconScale);
    e.tilt.position.y = full
      ? 0.35 + 0.8 * iconScale + Math.sin(t * 1.7 + e.angle * 3) * 0.08 * iconScale
      : 0.15 + 0.3 * iconScale;
    e.tilt.rotation.y = azim;
    e.tilt.rotation.x = tiltX;
    e.beam.scale.y = e.tilt.position.y;
    e.hit.position.y = e.tilt.position.y * 0.8;
    e.hit.scale.set(iconScale, iconScale * 1.4, iconScale);
    if (full && !e.icon) { e.icon = buildIcon(e.kind, e.color); e.tilt.add(e.icon); }
    if (e.icon) e.icon.visible = full;
    e.dot.visible = !full;
    if (!full) e.dot.scale.setScalar(1 + flash * 0.8);
    if (full) {
    if (e.key === selectedKey) e.icon.rotation.y += dt * 1.6;
    else e.icon.rotation.y = Math.sin(t * 0.9 + e.angle * 5) * 0.55;
    for (const mm of e.icon.userData.mats) mm.m.emissiveIntensity = mm.base + flash * 0.9;
    e.icon.traverse((o) => {
      if (o.userData.halo) { o.material.opacity = 0.12 + 0.12 * (0.5 + 0.5 * Math.sin(t * 5)); o.scale.setScalar(1 + 0.08 * Math.sin(t * 5)); }
      if (o.userData.rec) o.visible = Math.sin(t * 6) > 0;
      if (o.userData.blink !== undefined) o.material.opacity = 1, o.visible = ((t * 2.5) % 4) > o.userData.blink;
    });
    }

    e.beam.visible = full;
    e.beam.material.opacity = (stale ? 0.12 : 0.35) + flash * 0.5;
    e.marker.scale.setScalar(full ? 1 : 0.55);
    e.marker.material.opacity = (stale ? 0.35 : 0.8) + flash * 0.2;
    e.pulse.visible = full;
    const freq = 0.3 + strength * 1.5;
    const ph = (t * freq + e.angle) % 1;
    e.pulse.scale.setScalar(1 + ph * 3.2);
    e.pulse.material.opacity = stale ? 0 : (1 - ph) * 0.65;

    const alert = d.trk || d.fol || d.sus;
    e.warn.visible = !!alert && full;
    e.warn.material.opacity = alert ? 0.45 + 0.4 * Math.sin(t * (d.fol ? 9 : 4)) : 0;
    if (e.sel.visible) e.sel.rotation.z += dt * 1.5;

    const important = alert || e.key === selectedKey;
    const r = rank.get(e.key);
    e.label.visible = false;
    if (e.g.visible && e.appear > 0.5 && (full || camDist < 12)) {
      const prio = (e.key === selectedKey ? 0 : important ? 1 : 2) * 1000 + (e.isLan ? 500 : 0) + (r ?? 0);
      labelCandidates.push({ e, prio, stale });
    }
  }

  // label: prioritas (dipilih → peringatan → sinyal terkuat), lalu buang yang bertumpuk
  labelCandidates.sort((a, b) => a.prio - b.prio);
  const placed = [];
  const W = window.innerWidth, H = window.innerHeight;
  const tanHalf = Math.tan(THREE.MathUtils.degToRad(camera.fov / 2));
  const maxLabels = camDist < 12 ? 12 : 7;
  const wp3 = new THREE.Vector3();
  for (const { e, prio, stale } of labelCandidates) {
    if (placed.length >= maxLabels && e.key !== selectedKey) break;
    const d = e.data;
    const lh = 0.594 * labelScale, lw = 1.9 * labelScale;
    e.label.scale.set(lw, lh, 1);
    e.label.position.y = e.tilt.position.y + 0.75 * iconScale + 0.35 * labelScale;
    e.label.getWorldPosition(wp3);
    const depth = wp3.distanceTo(camera.position);
    wp3.project(camera);
    if (wp3.z > 1) continue;
    const px = (wp3.x * 0.5 + 0.5) * W, py = (-wp3.y * 0.5 + 0.5) * H;
    const ph = lh / (2 * depth * tanHalf) * H, pw = ph * (lw / lh);
    const rect = [px - pw / 2 - 3, py - ph / 2 - 3, px + pw / 2 + 3, py + ph / 2 + 3];
    const overlap = placed.some((q) => rect[0] < q[2] && rect[2] > q[0] && rect[1] < q[3] && rect[3] > q[1]);
    if (overlap && e.key !== selectedKey) continue;
    placed.push(rect);
    e.label.visible = true;
    const sub = e.isLan ? (KINDS[e.kind].label + ' · Wi-Fi') : `${d.rssi} dBm · ${fmtDist(d.dist)}`;
    drawLabel(e.label, d.name || KINDS[e.kind].label, sub, css(KINDS[e.kind].color), !!(d.fol || d.trk));
    e.label.material.opacity = stale ? 0.55 : 1;
  }

  renderer.render(scene, camera);
}
animate();

// ---------------------------------------------------------------- jembatan ke Android
window.SR = { update };
if (window.Android && window.Android.ready) {
  window.Android.ready();
} else if (location.search.includes('demo')) {
  import('./demo.js').then((m) => m.startDemo(update));
}
