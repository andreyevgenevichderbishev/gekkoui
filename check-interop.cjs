// Run after testDebugUnitTest in the Indigo workspace.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {CPU,avrInstruction} = require(process.env.AVR8JS || '../trunite-avr-test-tools/package');
const work = path.resolve(__dirname,'../Indigo17-Workbench/Panda-PA3');
const {flashlight}=require(path.join(work,'sim.cjs'));
const image = fs.readFileSync(path.join(work,'build/patched.bin'));
const profiles = fs.readFileSync(path.join(work,'build/profiles.bin'));
const frames = fs.readFileSync(path.join(__dirname,'app/build/p4-interop/frames.txt'),'ascii').trim().split(/\r?\n/);
assert.equal(frames.length,7);
function write(ee, bits) {
    assert.equal(bits.length%11,0);
    const bytes = bits.match(/.{11}/g).map(s=>{
        assert.match(s,/^0[01]{8}11$/);
        return parseInt(s.slice(1,9).split('').reverse().join(''),2);
    });
    assert.equal(bytes.shift(),0);
    assert(bytes.length<=132);
    const cpu=new CPU(Uint16Array.from({length:2048},(_,i)=>image.readUInt16LE(i*2)),256);
    cpu.SP=0x15f;
    cpu.data[0x33]=4; // already unlocked for EEPROM writes
    cpu.dataView.setUint16(4,0x60,true);
    cpu.data.set(bytes,0x60);
    cpu.data[18]=bytes.length;
    cpu.dataView.setUint16(28,0x60+bytes.length,true);
    const touched=[];
    cpu.writeHooks[0x3c]=v=>{
        const addr=cpu.data[0x3e];
        if(v&1) cpu.data[0x3d]=ee[addr];
        if(v&2){ assert(v&4);ee[addr]=cpu.data[0x3d];touched.push(addr) }
        cpu.data[0x3c]=v & ((v&2)?0xf8:0xfe);
        return true;
    };
    cpu.pc=0xf3e/2;
    for(let i=0;i<10000 && cpu.pc!==0xe6a/2;i++) avrInstruction(cpu);
    assert.equal(cpu.pc,0xe6a/2);
    assert.equal(cpu.data[23],bytes.length-4);
    assert.equal(touched.length,bytes.length-4);
    return touched;
}
const ee=Buffer.alloc(256,0xff);
ee.writeUInt16LE(0x1490,12);
const before=Buffer.from(ee.subarray(0,128));
for(let i=0;i<4;i++) {
    const addr=0x80+32*i;
    const touched=write(ee,frames[i]);
    assert.equal(touched[0],addr);
    assert.equal(touched[31],addr+31);
}
assert.deepEqual(ee.subarray(128),profiles);
ee.fill(0xff,128);
assert.equal(write(ee,frames[4]).length,128);
assert.deepEqual(ee.subarray(128),profiles);
assert.deepEqual(write(ee,frames[5]),[0x9e]);
assert.deepEqual(ee.subarray(0,128),before);
assert.equal(ee[0x9e],0xe0);
assert.deepEqual(write(ee,frames[6]),[14,15]);
assert.equal(ee.readUInt16LE(14),0x8ed8);
const l=flashlight(image,ee,3800,1050);
assert.equal(l.cpu.data[0xab],0xe0);
l.gesture(4);
l.ticks(false,155);
assert.equal(l.cpu.data[0xa8],0x38);
assert.equal(l.eeprom.readUInt16LE(12),0x1490);
console.log('OK: 4 individual profiles, 128-byte bank, active P3, calibration and 3.8 V display on emulated Panda UI');

const pa3=fs.readFileSync(path.join(__dirname,'app/build/p4-interop/pa3.txt'),'ascii').trim();
write(ee,pa3);
for(let i=0;i<4;i++) {
    const off=0x8c+i*32;
    assert.deepEqual([...ee.subarray(off,off+3)],[3*i+1,3*i+2,3*i+3]);
    const bank = Buffer.from(ee);
    bank[0x9e]=0x80+i*32;
    const dev=flashlight(image,bank,3800);
    dev.gesture(0,true);
    assert.equal(dev.cpu.data[0x7c],3*i+1);
    assert(dev.cpu.data[0x33]&2);
}
console.log('OK PA3: decimal input -> .eep -> optical frame -> LUT 1..12 and Moon in P0..P3');

// Cross-check both manuals against the actual profile bank and the PA3 model.
const nominal = fs.readFileSync(path.join(work,'build/model.csv'),'utf8').trim().split(/\r?\n/)
    .slice(1).map(row=>row.split(',')).filter(row=>row[2]==='4.2').map(row=>Math.round(+row[1]));
assert.equal(nominal.length,12);
for(const lang of ['ru','en']) for (const doc of ['controls','help']) {
    const html=fs.readFileSync(path.join(__dirname,'app/src/main/assets',doc+'-'+lang+'.html'),'utf8');
    const rows=cls=>html.split('<table class="'+cls+'">')[1].split('</tbody>')[0].split('<tbody>')[1]
        .trim().split(/\r?\n/).map(row=>[...row.matchAll(/<t[dh][^>]*>([^<]+)</g)].map(m=>m[1]));
    const levels=rows('nums pa3');
    assert.equal(levels.length,12);
    for(const [i,row] of levels.entries()){
        assert.equal(+row[0],i+1);
        assert.equal(+row[1],nominal[i]);
        assert.equal(+row[2].replace(',','.'),nominal[i]/1000);
    }
    const defaults=rows('nums');
    assert.equal(defaults.length,4);
    for(const [i,row] of defaults.entries()){
        assert.equal(row[0],'P'+i);
        assert.deepEqual(row.slice(1).map(Number),[...profiles.subarray(32*i+12,32*i+15)]);
    }
}
console.log('OK Russian and English tables in app help and controls');
