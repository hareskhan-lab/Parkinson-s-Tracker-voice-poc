"""Native menu, separate logs and perspective graph smoke test. Uses no personal data."""
import subprocess,time,re,pathlib,xml.etree.ElementTree as ET
out=pathlib.Path('ui-smoke');out.mkdir(exist_ok=True)
pkg='com.hareskhan.parkinsonvoicepoc'
def adb(*args):return subprocess.check_output(['adb',*map(str,args)])
def tree():
 for _ in range(8):
  adb('shell','rm','-f','/sdcard/rhythm.xml');adb('shell','uiautomator','dump','/sdcard/rhythm.xml')
  try:return ET.fromstring(adb('exec-out','cat','/sdcard/rhythm.xml'))
  except ET.ParseError:time.sleep(.7)
 raise AssertionError('No Android UI hierarchy')
def bounds(n):return list(map(int,re.findall(r'\d+',n.attrib['bounds'])))
def scroll(up=False):adb('shell','input','swipe',30,650 if up else 1700,30,1800 if up else 650,200)
def find(value,attribute='text'):
 for _ in range(16):
  n=next((n for n in tree().iter() if n.attrib.get(attribute,'').casefold()==value.casefold()),None)
  if n is not None:return n
  scroll();time.sleep(.2)
 raise AssertionError('Missing '+value)
def tap(value,attribute='text'):
 x1,y1,x2,y2=bounds(find(value,attribute));adb('shell','input','tap',(x1+x2)//2,(y1+y2)//2);time.sleep(.5)
def capture(name):
 (out/(name+'.png')).write_bytes(adb('exec-out','screencap','-p'));(out/(name+'.xml')).write_bytes(ET.tostring(tree()))
def launch():
 adb('shell','am','force-stop',pkg);adb('shell','am','start','-n',pkg+'/.MainActivity');time.sleep(1)
def home():tap('Back to Home','content-desc')
def graph():
 for _ in range(5):scroll(True)
 node=next(n for n in tree().iter() if n.attrib.get('content-desc','').startswith('Daily rhythm 3D cylinder.'))
 return bounds(node)
def count():
 for _ in range(5):
  nodes=list(tree().iter())
  summary=next((n for n in nodes if re.fullmatch(r'Recorded feelings · \d+',n.attrib.get('text',''))),None)
  if summary is not None:return int(summary.attrib['text'].rsplit(' ',1)[1])
  if any('No feelings recorded' in n.attrib.get('text','') for n in nodes):return 0
  scroll()
 raise AssertionError('Missing recorded-feelings summary')
adb('shell','wm','size','1080x2400');adb('shell','wm','density',420);launch();capture('tesla-home-phone')
for section,expected in [('Activity','Start activity'),('Meals','Log a meal'),('Sleep','Going to sleep'),('Watches & health','Import last 7 days'),('MyChart medications','Import medication file')]:
 tap(section);find(expected);capture('section-'+section.split()[0].lower());home()
tap('My daily rhythm');capture('cylinder-phone');assert count()==0
x1,y1,x2,y2=graph();x=(x1+x2)//2;y=(y1+y2)//2
adb('shell','input','swipe',x,y,x+150,y,500);assert count()==0,'Rotation saved a report'
x1,y1,x2,y2=graph();x=(x1+x2)//2;y=(y1+y2)//2
adb('shell','input','swipe',x,y+80,x,y-80,500);find('Undo last change');assert count()==1
launch();tap('My daily rhythm');assert count()==1,'Feeling did not persist'
tap('Recorded feelings · 1')
node=next(n for n in tree().iter() if re.fullmatch(r'\d{1,2}:\d{2} [AP]M   [+-]?\d+(?:\.\d+)?',n.attrib.get('text','')))
x1,y1,x2,y2=bounds(node);adb('shell','input','tap',(x1+x2)//2,(y1+y2)//2);find('Correct entry');capture('entry-correction');tap('Save');assert count()==1
adb('shell','wm','size','1800x2200');adb('shell','wm','density',320);launch();capture('tesla-home-unfolded');tap('My daily rhythm');capture('cylinder-unfolded');assert count()==1
print('Vertical menu, separate Activity/Meals/Sleep, health and MyChart screens, rotation, recording, restart persistence and correction passed at phone/unfolded sizes.')
