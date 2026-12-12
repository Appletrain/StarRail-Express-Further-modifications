const fs = require('node:fs');
const path = require('node:path');

const RATE = 48000;
const TURN = 2 * Math.PI;
const pitch = note => 440 * 2 ** ((note - 69) / 12);
const smooth = value => {
  const amount = Math.min(1, Math.max(0, value));
  return amount * amount * (3 - 2 * amount);
};

function noiseBetween(low, high, seed) {
  const attack = 1 - Math.exp(-TURN * high / RATE);
  const release = 1 - Math.exp(-TURN * low / RATE);
  let upper = 0;
  let lower = 0;
  return () => {
    seed ^= seed << 13;
    seed ^= seed >>> 17;
    seed ^= seed << 5;
    const noise = (seed >>> 0) / 2147483648 - 1;
    upper += attack * (noise - upper);
    lower += release * (noise - lower);
    return upper - lower;
  };
}

function makeMix(duration) {
  const frames = Math.round(duration * RATE);
  const channels = Array.from({length: 2}, () => new Float32Array(frames));
  const room = Array.from({length: 2}, () => new Float32Array(frames));

  function place(start, length, pan, wet, sampleAt) {
    const first = Math.round(start * RATE);
    const last = Math.min(frames - first, Math.round(length * RATE));
    const angle = (pan + 1) * Math.PI / 4;
    const left = Math.cos(angle);
    const right = Math.sin(angle);
    for (let offset = 0; offset < last; offset++) {
      const time = offset / RATE;
      const value = sampleAt(time) * smooth((length - time) / 0.06);
      const frame = first + offset;
      channels[0][frame] += value * left;
      channels[1][frame] += value * right;
      room[0][frame] += value * left * wet;
      room[1][frame] += value * right * wet;
    }
  }

  function keys(start, note, gain, pan, bright = 1) {
    const frequency = TURN * pitch(note);
    place(start, 3.2, pan, 0.32, time => {
      const phase = frequency * time;
      return gain * smooth(time / 0.012) * (
        0.62 * Math.exp(-time * 1.55) * (Math.sin(phase) + 0.17 * Math.sin(phase * 1.0009))
        + bright * (0.28 * Math.exp(-time * 4.2) * Math.sin(phase * 2.004 + 0.22)
          + 0.14 * Math.exp(-time * 6.2) * Math.sin(phase * 3.013)
          + 0.05 * Math.exp(-time * 11) * Math.sin(phase * 5.033)));
    });
  }

  function strings(start, length, notes, gain, roughness = 1, attack = 1.4) {
    for (const [index, note] of notes.entries()) {
      for (const side of [-1, 1]) {
        const lag = 0.037 * index + (side === 1 ? 0.076 : 0);
        const frequency = TURN * pitch(note) * (1 + side * (0.0015 + index * 0.00027));
        place(start + lag, length - lag, side * 0.71, 0.24, time => {
          const phase = frequency * time + 0.16 * Math.sin(TURN * (4.2 + index * 0.3) * time + side);
          const breath = 0.92 + 0.08 * Math.sin(TURN * 0.43 * time + index);
          return gain * smooth(time / attack) * smooth((length - lag - time) / 1.18) * breath
            * (0.57 * Math.sin(phase + index) + roughness * (0.22 * Math.sin(2 * phase + side)
              + 0.10 * Math.sin(3 * phase) + 0.05 * Math.sin(5 * phase)));
        });
      }
    }
  }

  function bass(start, length, note, gain, attack = 0.31) {
    const frequency = TURN * pitch(note);
    place(start, length, 0, 0.10, time => {
      const phase = frequency * time + 0.10 * Math.sin(TURN * 2.4 * time);
      return gain * smooth(time / attack) * smooth((length - time) / 0.95)
        * (0.69 * Math.sin(phase) + 0.23 * Math.sin(2 * phase) + 0.08 * Math.sin(3 * phase));
    });
  }

  function metal(start, note, gain, pan, decay = 1) {
    const frequency = TURN * pitch(note);
    const partials = [[1, 0.66, 1.18], [2.003, 0.25, 1.77], [2.4, 0.12, 4.3],
      [3.012, 0.16, 3.2], [4.173, 0.069, 6.4], [6.11, 0.029, 10]];
    place(start, Math.min(4.2 / decay, 5.4), pan, 0.43, time => {
      let sum = 0;
      for (const [ratio, level, damping] of partials) {
        sum += level * Math.sin(frequency * ratio * time) * Math.exp(-damping * time * decay);
      }
      return gain * smooth(time / 0.019) * sum;
    });
  }

  function tap(start, gain, pan, seed, color = 1) {
    const body = noiseBetween(385 * color, 6200 * color, seed);
    place(start, 0.17, pan, 0.15, time => gain * smooth(time / 0.002) * Math.exp(-time * 47)
      * (0.75 * body() + 0.22 * Math.sin(TURN * 427 * color * time)));
  }

  function drum(start, note, gain, pan) {
    const frequency = pitch(note);
    const skin = noiseBetween(74, 1050, 901 + Math.round(start * 1000));
    place(start, 0.64, pan, 0.17, time => {
      const phase = TURN * (frequency * time + 1.12 * (1 - Math.exp(-time * 24)));
      return gain * smooth(time / 0.004) * (Math.sin(phase) * Math.exp(-time * 11)
        + 0.31 * Math.sin(phase * 2.42) * Math.exp(-time * 21) + 0.63 * skin() * Math.exp(-time * 27));
    });
  }

  function write(filename, tail, ceiling) {
    const taps = [[0.028, 0.29], [0.046, 0.24], [0.069, -0.13], [0.097, 0.22],
      [0.133, 0.18], [0.189, -0.15], [0.263, 0.16], [0.367, 0.15], [0.519, 0.13],
      [0.711, 0.092], [1.01, 0.087], [1.27, 0.060], [1.64, 0.045]];
    for (const [index, [delay, gain]] of taps.entries()) {
      for (const side of [0, 1]) {
        const shift = Math.round((delay + side * 0.0031 * (index % 3 + 1)) * RATE);
        const input = room[(index + side) % 2];
        let filtered = 0;
        for (let frame = shift; frame < frames; frame++) {
          filtered += (0.16 - index * 0.007) * (input[frame - shift] - filtered);
          channels[side][frame] += gain * filtered;
        }
      }
    }
    let peak = 0;
    for (const channel of channels) {
      let previous = 0;
      let dcFree = 0;
      for (let frame = 0; frame < frames; frame++) {
        const input = channel[frame];
        dcFree = input - previous + 0.9981 * dcFree;
        previous = input;
        channel[frame] = dcFree * smooth((frames - frame - 1) / (tail * RATE));
        peak = Math.max(peak, Math.abs(channel[frame]));
      }
    }
    const gain = Math.min(1, ceiling / peak);
    const dataLength = frames * 4;
    const output = Buffer.alloc(44 + dataLength);
    output.write('RIFF', 0);
    output.writeUInt32LE(36 + dataLength, 4);
    output.write('WAVEfmt ', 8);
    output.writeUInt32LE(16, 16);
    output.writeUInt16LE(1, 20);
    output.writeUInt16LE(2, 22);
    output.writeUInt32LE(RATE, 24);
    output.writeUInt32LE(RATE * 4, 28);
    output.writeUInt16LE(4, 32);
    output.writeUInt16LE(16, 34);
    output.write('data', 36);
    output.writeUInt32LE(dataLength, 40);
    for (let frame = 0; frame < frames; frame++) {
      for (const side of [0, 1]) {
        output.writeInt16LE(Math.round(channels[side][frame] * gain * 32767), 44 + frame * 4 + side * 2);
      }
    }
    fs.writeFileSync(filename, output);
  }

  return {place, keys, strings, bass, metal, tap, drum, write};
}

const THEMES = {
  default: {
    chords: [[0, 4.6, [34, 46, 53, 57, 60]], [2.6, 4.4, [43, 55, 62, 65, 69]],
      [5.3, 3.8, [45, 57, 61, 67]], [7.8, 4.7, [38, 50, 57, 64, 65]]],
    melody: [[0.08, 65], [1.36, 72], [1.86, 69], [4.04, 67], [4.77, 70], [5.47, 74],
      [6.38, 73], [7.86, 62], [7.94, 69], [8.63, 64]],
  },
  passengers: {
    chords: [[0, 4.6, [34, 46, 53, 57, 60]], [2.4, 4.7, [36, 48, 55, 62, 64]],
      [5.3, 3.5, [45, 53, 57, 60, 64]], [7.52, 5.1, [41, 53, 57, 60, 67]]],
    melody: [[0.06, 65], [0.78, 69], [1.5, 72], [2.26, 74], [3.23, 76], [3.99, 74],
      [4.75, 72], [5.53, 69], [6.26, 67], [7.54, 69], [7.59, 72], [7.67, 77], [8.59, 79]],
    decorate: mix => {
      mix.strings(2.45, 3.9, [69, 72], 0.047, 0.6, 2.11);
      mix.metal(7.53, 77, 0.107, 0.37, 0.89);
      mix.metal(9.16, 72, 0.079, -0.22, 0.91);
    },
  },
  killers: {
    chords: [[0, 3.8, [38, 45, 50, 53]], [2.32, 4.0, [39, 46, 54, 58]],
      [4.8, 3.9, [36, 43, 55, 58]], [7.38, 5.2, [38, 45, 50, 52, 58]]],
    melody: [[0.05, 65], [0.82, 63], [1.65, 62], [3.0, 57], [3.74, 58], [4.56, 53],
      [5.8, 55], [6.55, 52], [7.44, 50], [7.56, 58], [9.0, 57]],
    decorate: mix => {
      for (const [index, start] of [0.76, 1.61, 2.49, 3.44, 4.37, 5.39, 6.6, 7.42].entries()) {
        mix.drum(start, 27 + index % 2, 0.123 - 0.005 * index, index % 2 ? -0.15 : 0.15);
      }
      mix.strings(5.38, 4.7, [45, 46, 50], 0.074, 1.8, 1.25);
    },
  },
  gambler: {
    chords: [[0, 3.8, [38, 50, 53, 60, 64]], [2.22, 4.0, [43, 50, 59, 65, 69]],
      [4.76, 3.64, [45, 52, 55, 61, 70]], [7.42, 5.1, [38, 53, 57, 64, 71]]],
    melody: [[0.12, 65], [0.48, 69], [0.69, 72], [1.25, 64], [1.64, 69], [2.23, 67], [2.47, 71],
      [2.84, 74], [3.32, 76], [3.7, 69], [4.32, 67], [5.01, 65], [5.27, 67], [5.68, 73], [6.12, 76],
      [6.77, 75], [7.32, 76], [7.54, 74], [8.49, 69], [8.9, 71]],
    decorate: mix => {
      for (const [index, start] of [0.42, 0.73, 1.51, 1.96, 2.43, 3.03, 3.57, 4.01, 4.29, 5.39, 5.97, 6.68, 7.09].entries()) {
        mix.tap(start, 0.092, index % 2 ? 0.43 : -0.37, 7081 + index, 1.43);
      }
      mix.metal(7.59, 81, 0.092, 0.42, 2.4);
    },
  },
  recorder: {
    chords: [[0, 4.2, [38, 50, 57, 60, 64]], [2.52, 4.1, [36, 48, 55, 59, 64]],
      [5.06, 4.18, [43, 53, 55, 62, 64]], [7.63, 4.9, [38, 50, 57, 64, 65]]],
    melody: [[0.08, 62], [0.80, 65], [1.42, 69], [1.62, 64], [2.72, 55], [3.41, 60], [3.99, 64],
      [4.20, 59], [5.28, 67], [5.97, 70], [6.55, 74], [6.76, 69], [7.8, 62], [8.41, 65], [8.68, 64]],
    decorate: mix => {
      for (let phrase = 0; phrase < 3; phrase++) {
        for (const [index, offset] of [0.03, 0.15, 0.34, 0.47, 0.55, 0.79, 1.21, 1.32].entries()) {
          mix.tap(0.30 + phrase * 2.52 + offset, 0.061 + 0.008 * (index % 3),
            -0.36 + 0.078 * index, 9941 + phrase * 102 + index, 0.87);
        }
        mix.metal(2.02 + phrase * 2.52, 77 - 2 * phrase, 0.063, 0.29, 2.9);
      }
    },
  },
  nian_shou: {
    chords: [[0, 4.65, [38, 45, 50, 55, 60]], [2.47, 4.5, [43, 50, 55, 60, 65]],
      [5.34, 4.15, [36, 43, 48, 55, 62]], [7.68, 4.95, [38, 45, 50, 53, 60]]],
    melody: [[0.14, 62], [0.8, 65], [1.13, 67], [1.85, 69], [2.56, 72], [3.24, 74], [3.62, 72],
      [4.31, 69], [5.39, 67], [5.74, 65], [6.77, 69], [7.52, 65], [7.85, 62], [8.15, 57]],
    decorate: mix => {
      for (const [index, start] of [0.18, 0.63, 1.31, 2.09, 2.55, 3.54, 4.09, 4.42, 5.44, 6.25, 7.34, 7.82].entries()) {
        mix.drum(start, 35 + index % 3, index % 4 === 0 ? 0.174 : 0.102, index % 2 ? -0.20 : 0.28);
      }
      mix.metal(0.13, 45, 0.123, -0.36, 0.67);
      mix.metal(7.84, 50, 0.171, 0.37, 0.71);
    },
  },
  greed: {
    chords: [[0, 4.1, [38, 50, 53, 57, 64]], [2.40, 4.1, [34, 46, 53, 56, 60]],
      [4.88, 4.1, [35, 47, 54, 57, 62]], [7.36, 5.24, [38, 50, 53, 57, 65]]],
    melody: [[0.1, 62], [0.89, 65], [1.57, 69], [2.26, 64], [2.95, 68], [3.62, 72],
      [4.27, 70], [5.0, 71], [5.39, 74], [5.74, 78], [6.44, 74], [7.37, 69], [7.44, 74], [8.41, 77]],
    decorate: mix => {
      for (let index = 0; index < 18; index++) {
        const start = 0.44 + index * 0.36;
        const note = (start < 2.4 ? [74, 77, 81] : start < 4.88 ? [72, 77, 80] : [74, 78, 81])[index % 3];
        mix.metal(start, note, 0.039 + 0.0023 * index, -0.48 + 0.32 * (index % 4), 3.2);
        if (index > 7) mix.tap(start + 0.101, 0.058, 0.41, 661 + index, 1.88);
      }
      mix.drum(7.35, 39, 0.131, 0.1);
      mix.metal(7.4, 81, 0.176, 0.35, 1.13);
    },
  },
  sloth: {
    chords: [[0, 5.3, [38, 50, 53, 57, 59]], [2.7, 5.1, [40, 52, 55, 58, 62]],
      [5.6, 4.9, [41, 53, 57, 60, 64]], [8.4, 4.2, [38, 50, 57, 64, 65]]],
    melody: [[0.35, 69], [1.62, 65], [2.88, 62], [4.56, 64], [5.93, 67], [7.07, 65], [8.51, 62], [9.33, 64]],
    decorate: mix => {
      mix.metal(0.44, 81, 0.077, 0.45, 1.28);
      mix.metal(2.94, 74, 0.075, -0.42, 1.05);
      mix.metal(5.96, 79, 0.075, 0.36, 1.04);
      mix.metal(8.59, 74, 0.056, -0.31, 0.88);
    },
  },
};

function renderTheme(outputDir, name, score) {
  const mix = makeMix(12.6);
  mix.bass(0, 1.08, 38, 0.085, 0.06);
  const rootNote = score.chords[0][2][0];
  mix.strings(0.10, 11.4, [rootNote + 11, rootNote + 18], 0.028, 1.5, 2.2);
  for (const [start, length, [root, ...notes]] of score.chords) {
    mix.bass(start, length - 0.43, root, name === 'sloth' ? 0.091 : 0.120);
    mix.strings(start, length, notes, name === 'passengers' ? 0.055 : 0.048,
      name === 'killers' ? 1.48 : name === 'sloth' ? 0.57 : 1,
      name === 'sloth' ? 2.7 : 1.38);
    mix.keys(start + 0.03, root + 12, 0.082, -0.23, 0.47);
  }
  for (const [index, [start, note]] of score.melody.entries()) {
    mix.keys(start, note, (name === 'sloth' ? 0.105 : 0.135) - (index % 3) * 0.017,
      (index % 4 - 1.5) * 0.14, name === 'sloth' ? 0.38 : 0.55);
  }
  score.decorate?.(mix);
  mix.write(path.join(outputDir, `theme_${name}.wav`), 0.65, 0.85);
}

function renderIntro(outputDir) {
  const mix = makeMix(3.78);
  mix.bass(0.06, 3.84, 38, 0.162);
  mix.strings(0, 4.4, [45, 50, 51, 56], 0.061, 1.38);
  for (const [start, note, gain, pan] of [[0.77, 50, 0.148, -0.17], [1.74, 53, 0.126, -0.08],
    [2.59, 56, 0.137, 0.14], [3.32, 52, 0.103, -0.21]]) {
    mix.keys(start, note, gain, pan, 0.52);
  }
  mix.write(path.join(outputDir, 'intro.wav'), 0.29, 0.85);
}

function renderEffects(outputDir) {
  function effect(name, seconds, fade, compose) {
    const mix = makeMix(seconds);
    compose(mix);
    mix.write(path.join(outputDir, `sfx_${name}.wav`), fade, 0.82);
  }

  effect('brake', 4.04, 0.31, mix => {
    for (const side of [-1, 1]) {
      const rumble = noiseBetween(32, 162, 1212 + side);
      const hiss = noiseBetween(300, 2700, 2277 + side);
      mix.place(0, 4.02, side * 0.59, 0.17, time => {
        const ties = 0.33 + 0.67 * Math.pow(0.5 + 0.5 * Math.cos(TURN * (8.6 * time - 0.83 * time * time)), 3);
        const air = smooth(time / 0.28) * smooth((3.95 - time) / 0.76);
        const brakes = smooth((time - 0.84) / 1.18) * smooth((3.54 - time) / 0.61);
        return air * ties * (0.58 * rumble() + 0.047 * Math.sin(TURN * (53 * time - 3.2 * time * time)))
          + brakes * (0.198 * hiss() + 0.028 * Math.sin(TURN * (695 * time - 52 * time * time)));
      });
    }
  });

  effect('paper', 0.52, 0.12, mix => {
    const fiber = noiseBetween(720, 7300, 2024);
    mix.place(0, 0.41, -0.16, 0.13, time => {
      const flutter = 0.28 + 0.72 * Math.pow(Math.sin(TURN * (13.5 * time - 11 * time * time)), 2);
      return 0.67 * fiber() * flutter * smooth(time / 0.013) * Math.exp(-time * 10.6);
    });
  });

  effect('land', 0.64, 0.2, mix => {
    const clack = noiseBetween(250, 5400, 4218);
    const fibers = noiseBetween(440, 7200, 3219);
    mix.place(0, 0.25, 0.09, 0.13, time => smooth(time / 0.002)
      * (0.63 * clack() * Math.exp(-time * 34) + 0.54 * Math.sin(TURN * 144 * time) * Math.exp(-time * 35)));
    mix.place(0.021, 0.25, -0.16, 0.11, time => 0.51 * fibers() * smooth(time / 0.017) * Math.exp(-time * 14));
  });

  effect('stamp', 1.1, 0.24, mix => {
    const surface = noiseBetween(160, 3200, 801);
    mix.place(0, 0.65, 0.035, 0.24, time => {
      const mass = Math.sin(TURN * (83 * time + 1.98 * (1 - Math.exp(-time * 23))));
      return smooth(time / 0.003) * (0.74 * surface() * Math.exp(-time * 33)
        + 0.71 * mass * Math.exp(-time * 12) + 0.17 * Math.sin(TURN * 238 * time) * Math.exp(-time * 24));
    });
    mix.tap(0.016, 0.22, 0.14, 211, 0.74);
  });

  effect('bell', 4.35, 0.55, mix => {
    const reveal = 2.2;
    mix.metal(0.03, 50, 0.32, -0.22, 1.15);
    mix.metal(0.05, 39, 0.13, 0.17, 1.28);
    for (const side of [-1, 1]) {
      const friction = noiseBetween(240, 2070, 2810 + side);
      const breath = noiseBetween(81, 550, 6194 + side);
      mix.place(0, reveal + 1.46, side * 0.58, 0.26, time => {
        const approach = smooth(time / reveal) * Math.exp(-Math.max(0, time - reveal) * 3.7);
        const bow = TURN * ((151 + 9 * side) * time + 26 * time * time + 0.36 * Math.sin(TURN * 1.1 * time));
        const low = TURN * ((47 + 2.8 * side) * time + 2.3 * time * time);
        return approach * (0.106 * Math.sin(low) + 0.083 * Math.sin(2.06 * low)
          + 0.049 * (Math.sin(bow) + 0.34 * Math.sin(2.43 * bow))
          + 0.29 * friction() + 0.37 * breath());
      });
    }
  });

  effect('heartbeat', 0.40, 0.09, mix => {
    const impact = noiseBetween(62, 1050, 2859);
    mix.place(0, 0.31, 0, 0.11, time => {
      const phase = TURN * (55 * time + 1.7 * (1 - Math.exp(-time * 23)));
      return smooth(time / 0.012) * (0.68 * Math.sin(phase) * Math.exp(-time * 16)
        + 0.25 * Math.sin(2.17 * phase) * Math.exp(-time * 32) + 0.57 * impact() * Math.exp(-time * 23));
    });
  });

  effect('ember', 0.58, 0.045, mix => {
    for (const [index, [start, gain, pan]] of [[0, 0.90, 0.02], [0.048, 0.53, -0.27],
      [0.099, 0.64, 0.35], [0.157, 0.42, -0.38], [0.237, 0.28, 0.25],
      [0.312, 0.33, -0.10], [0.449, 0.16, 0.38]].entries()) {
      const fibers = noiseBetween(890 + 95 * index, 5900 + 220 * index, 5060 + index);
      mix.place(start, 0.12, pan, 0, time => gain * fibers() * smooth(time / 0.003) * Math.exp(-time * 39));
    }
  });
}

const outputDir = process.argv[2];
if (!outputDir) throw new Error('Usage: node render.cjs <wav-output-dir>');
fs.mkdirSync(outputDir, {recursive: true});
renderIntro(outputDir);
for (const [name, score] of Object.entries(THEMES)) renderTheme(outputDir, name, score);
renderEffects(outputDir);
