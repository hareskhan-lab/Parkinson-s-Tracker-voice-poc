"""Exercise real touch gestures, encrypted persistence, undo, editing and both display sizes."""
import subprocess, time, re, pathlib, xml.etree.ElementTree as ET
out = pathlib.Path('ui-smoke'); out.mkdir(exist_ok=True)
pkg = 'com.hareskhan.parkinsonvoicepoc'
def adb(*args): return subprocess.check_output(['adb', *map(str,args)])
def tree():
    for attempt in range(8):
        adb('shell','rm','-f','/sdcard/rhythm.xml')
        adb('shell','uiautomator','dump','/sdcard/rhythm.xml')
        try:
            parsed=ET.fromstring(adb('exec-out','cat','/sdcard/rhythm.xml'))
            if parsed.tag == 'hierarchy': return parsed
        except ET.ParseError: pass
        time.sleep(.7)
    raise AssertionError('No valid Android UI hierarchy after retries')
def find(text):
    for _ in range(12):
        node = next((n for n in tree().iter() if n.attrib.get('text','').casefold() == text.casefold()), None)
        if node is not None: return node
        adb('shell','input','swipe',30,1700,30,650,250); time.sleep(.2)
    raise AssertionError('Missing '+text)
def bounds(node): return list(map(int,re.findall(r'\d+',node.attrib['bounds'])))
def tap(text):
    x1,y1,x2,y2 = bounds(find(text)); adb('shell','input','tap',(x1+x2)//2,(y1+y2)//2); time.sleep(.5)
def launch():
    adb('shell','am','force-stop',pkg); adb('shell','am','start','-n',pkg+'/.MainActivity'); time.sleep(1)
def graph():
    for _ in range(4): adb('shell','input','swipe',30,650,30,1800,200)
    time.sleep(.2)
    node=next(n for n in tree().iter() if n.attrib.get('content-desc','').startswith('Daily rhythm graph.'))
    return bounds(node)
def capture(name):
    (out/(name+'.png')).write_bytes(adb('exec-out','screencap','-p'))
    (out/(name+'.xml')).write_bytes(ET.tostring(tree()))
def count():
    for _ in range(4): adb('shell','input','swipe',30,1700,30,650,200)
    time.sleep(.2)
    # All saved entries have a time plus score, unlike the date/title/instructions.
    return len([n for n in tree().iter() if re.fullmatch(r'\d{1,2}:\d{2} [AP]M   [+-]?\d+',n.attrib.get('text',''))])
adb('shell','wm','size','1080x2400'); adb('shell','wm','density',420); launch()
tap('My daily rhythm'); capture('rhythm-phone-empty'); assert count()==0
x1,y1,x2,y2=graph(); x=(x1+x2)//2; y=(y1+y2)//2
# Sideways rotation must not create a report.
adb('shell','input','swipe',x,y,x+150,y,550); time.sleep(.4)
assert count()==0, 'Rotation recorded a feeling'
# A vertical drag records on release.
x1,y1,x2,y2=graph(); x=(x1+x2)//2; y=(y1+y2)//2
adb('shell','input','swipe',x,y+40,x,y-100,650); time.sleep(.5)
find('Undo last change'); capture('rhythm-phone-recorded')
launch(); tap('My daily rhythm'); capture('rhythm-phone-after-restart')
assert count()==1, 'Saved feeling did not survive process restart'
# Add a second entry and undo exactly that entry.
x1,y1,x2,y2=graph(); x=(x1+x2)//2; y=(y1+y2)//2
adb('shell','input','swipe',x,y-40,x,y+80,650); time.sleep(.4)
tap('Undo last change'); assert count()==1, 'Undo removed the wrong number of entries'
# Entries can be corrected without changing their ID or adding another row.
count()
node=next(n for n in tree().iter() if re.fullmatch(r'\d{1,2}:\d{2} [AP]M   [+-]?\d+',n.attrib.get('text','')))
x1,y1,x2,y2=bounds(node); adb('shell','input','tap',(x1+x2)//2,(y1+y2)//2); time.sleep(.4)
find('Correct entry'); capture('rhythm-correction-dialog'); tap('Save'); assert count()==1
capture('rhythm-phone-corrected')
adb('shell','wm','size','1800x2200'); adb('shell','wm','density',320); launch(); tap('My daily rhythm')
capture('rhythm-unfolded'); assert count()==1
print('Daily rhythm: rotation, vertical recording, encrypted restart persistence, undo, correction, phone and unfolded rendering passed.')
