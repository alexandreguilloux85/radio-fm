// Les segments AAC d’Europe 2 commencent par un ou plusieurs blocs ID3.
function id3Title(bytes) {
  const latin = new TextDecoder('windows-1252');
  const fields = {};
  const number = (i, synchsafe) => {
    let n=0;
    for (let k=i;k<i+4;k++) n=n*(synchsafe?128:256)+bytes[k];
    return n;
  };
  let tag=0;
  while (tag+10<=bytes.length && latin.decode(bytes.subarray(tag,tag+3))==='ID3') {
    const version=bytes[tag+3], end=tag+10+number(tag+6,true);
    if (![3,4].includes(version) || end>bytes.length) break;
    for (let frame=tag+10;frame+10<=end;) {
      const id=latin.decode(bytes.subarray(frame,frame+4));
      const size=number(frame+4,version===4), start=frame+10;
      if (!size || start+size>end) break;
      if (id==='TIT2' || id==='TPE1') {
        const encoding=['windows-1252','utf-16','utf-16be','utf-8'][bytes[start]];
        if (encoding) fields[id]=new TextDecoder(encoding).decode(bytes.subarray(start+1,start+size)).split('\0')[0].trim();
      }
      frame=start+size;
    }
    tag=end;
  }
  return fields.TIT2 ? [fields.TPE1,fields.TIT2].filter(Boolean).join(' — ') : '';
}
async function hlsTitle(url,signal) {
  async function playlist(address) {
    const response=await fetch(address,{signal,cache:'no-store'});
    if (!response.ok) throw Error('Playlist indisponible');
    const lines=(await response.text()).split(/\r?\n/);
    const entries=lines.filter(line=>line && !line.startsWith('#')).map(line=>new URL(line,response.url).href);
    return {master:lines.some(line=>line.startsWith('#EXT-X-STREAM-INF')),entries};
  }
  let list=await playlist(url);
  if (list.master) list=await playlist(list.entries[0]);
  const segment=list.entries.at(-1);
  if (!segment) return '';
  const response=await fetch(segment,{signal,headers:{Range:'bytes=0-8191'}});
  if (!response.ok) return '';
  const reader=response.body.getReader(), prefix=new Uint8Array(8192);
  let used=0;
  try {
    while (used<prefix.length) {
      const {value,done}=await reader.read();
      if (done) break;
      const n=Math.min(value.length,prefix.length-used);
      prefix.set(value.subarray(0,n),used);
      used+=n;
    }
    return id3Title(prefix.subarray(0,used));
  } finally { await reader.cancel(); }
}
