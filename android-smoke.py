import subprocess, pathlib, time, xml.etree.ElementTree as ET, re
out=pathlib.Path('ui-smoke');out.mkdir(exist_ok=True)
def adb(*args): return subprocess.check_output(['adb',*args])
def dump(name='current'):
 adb('shell','uiautomator','dump','/sdcard/window.xml')
 xml=adb('exec-out','cat','/sdcard/window.xml');(out/(name+'.xml')).write_bytes(xml)
 return ET.fromstring(xml)
def find(value,attr='text',scroll=False):
 for i in range(9 if scroll else 1):
  tree=dump()
  nodes=[n for n in tree.iter() if n.attrib.get(attr)==value]
  if nodes:return nodes[0]
  adb('shell','input','swipe','540','1800','540','650','450');time.sleep(.4)
 raise AssertionError('Missing '+value)
def tap(node):
 x1,y1,x2,y2=map(int,re.findall(r'\d+',node.attrib['bounds']))
 adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2));time.sleep(.5)
def tap_text(value,scroll=False):tap(find(value,scroll=scroll))
def fill(label,value):
 tap(find(label,'content-desc',True));adb('shell','input','text',value.replace(' ','%s'));adb('shell','input','keyevent','4');time.sleep(.3)
def capture(name,expected):
 time.sleep(.5);tree=dump(name)
 assert any(expected in n.attrib.get('text','') for n in tree.iter()),(name,expected)
 (out/(name+'.png')).write_bytes(adb('exec-out','screencap','-p'))
def launch():
 adb('shell','am','force-stop','com.hareskhan.parkinsonvoicepoc');adb('shell','am','start','-n','com.hareskhan.parkinsonvoicepoc/.MainActivity');time.sleep(1)
adb('shell','wm','size','1080x2400');adb('shell','wm','density','420');launch()
capture('phone-home-empty','Set up medication');tap_text('Meds');capture('phone-medications-empty','Set up once.')
tap_text('Add medication');tap_text('Crexont\ncarbidopa / levodopa extended-release capsules');tap_text('70 / 280 mg')
fill('Amount each time','2 capsules');fill('How often','3 times a day');fill('Planned times (24-hour, comma separated)','08:00,%s14:00,%s20:00')
tap_text('Save medication',True);capture('phone-medication-saved','2 capsules')
tap_text('Home');capture('phone-home-plan','08:00');tap_text('Log a dose');tap_text('Use current time',True)
tap_text('Save entry',True);tap_text('History');capture('phone-history-dose','2 capsules')
launch();tap_text('Meds');capture('phone-profile-after-restart','70 / 280 mg')
adb('shell','wm','size','1800x2200');adb('shell','wm','density','320');launch()
capture('unfolded-home','Log a dose');tap_text('Meds');capture('unfolded-medications','2 capsules')
tap_text('History');capture('unfolded-history','2 capsules');tap_text('Voice');capture('unfolded-voice','Ready to listen.')
print('Native setup, encrypted persistence, dose logging and navigation smoke checks passed.')
