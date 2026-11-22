import json,subprocess,time,hashlib,struct
from pathlib import Path
p=Path(__file__).resolve().parent
exe='/nix/store/0a26s8sylp1qki89jr2hsca2bprv68w5-wireshark-cli-4.6.9/bin/tshark'
commands=[]
def run(args,name):
 t=time.monotonic();r=subprocess.run([exe]+args,cwd=p,capture_output=True);(p/(name+'.stdout')).write_bytes(r.stdout);(p/(name+'.stderr')).write_bytes(r.stderr)
 commands.append({'argv':[exe]+args,'exit':r.returncode,'elapsed_seconds':time.monotonic()-t,'stdout':name+'.stdout','stderr':name+'.stderr'});assert r.returncode==0
run(['--version'],'version')
run(['-r','ipv4frags.pcap','-n','-T','fields','-E','header=y','-e','frame.number','-e','ip.src','-e','ip.dst','-e','ip.id','-e','ip.flags.mf','-e','ip.frag_offset','-e','icmp.type'],'summary')
run(['-r','ipv4frags.pcap','-n','-q','-z','io,phs'],'protocols')
pred='ip.flags.mf == 1 || ip.frag_offset > 0'
run(['-r','ipv4frags.pcap','-n','-Y',pred,'-T','fields','-e','frame.number'],'selected')
run(['-r','ipv4frags.pcap','-n','-Y',pred,'-F','pcap','-w','fragments.pcap'],'export')
run(['-r','fragments.pcap','-n','-T','fields','-e','frame.number','-e','ip.flags.mf','-e','ip.frag_offset'],'export_check')
def packets(path):
 d=path.read_bytes(); magic=d[:4];endian={b'\xd4\xc3\xb2\xa1':'<',b'\xa1\xb2\xc3\xd4':'>',b'\x4d\x3c\xb2\xa1':'<'}[magic]
 link=struct.unpack(endian+'I',d[20:24])[0];assert link==1,link
 out=[];pos=24
 while pos<len(d):
  sec,usec,cap,orig=struct.unpack(endian+'IIII',d[pos:pos+16]);pos+=16;raw=d[pos:pos+cap];pos+=cap
  assert raw[12:14]==b'\x08\x00';ip=raw[14:];flags=struct.unpack('!H',ip[6:8])[0];off=flags&8191;mf=bool(flags&8192);ihl=(ip[0]&15)*4
  out.append({'raw':raw,'fragment':mf or off>0,'mf':mf,'offset_units8':off,'icmp_type':ip[ihl] if ip[9]==1 and off==0 else None})
 return out
src=packets(p/'ipv4frags.pcap');dst=packets(p/'fragments.pcap');indices=[i+1 for i,x in enumerate(src) if x['fragment']];native=[int(x) for x in (p/'selected.stdout').read_text().split()]
checks={'source_packets':len(src),'fragment_indices_stdlib':indices,'fragment_indices_tshark':native,'selected_indices_equal':indices==native,'export_raw_packets_equal':[x['raw'] for x in src if x['fragment']]==[x['raw'] for x in dst],'has_echo_request':any(x['icmp_type']==8 for x in src),'has_echo_reply':any(x['icmp_type']==0 for x in src),'has_fragments':bool(indices),'independence':'stdlib Ethernet/IPv4 header decode; exact counts not predeclared expected values; checks external qualitative source description and export integrity, not root cause'}
(p/'checks.json').write_text(json.dumps(checks,indent=2)+'\n');(p/'commands.json').write_text(json.dumps(commands,indent=2)+'\n')
assert all(checks[k] for k in ['selected_indices_equal','export_raw_packets_equal','has_echo_request','has_echo_reply','has_fragments'])
print(json.dumps(checks))
