import subprocess,pathlib,time,xml.etree.ElementTree as ET,re
out=pathlib.Path('ui-smoke');out.mkdir(exist_ok=True)
def adb(*args):return subprocess.check_output(['adb',*args])
def dump(name='current'):
 adb('shell','uiautomator','dump','/sdcard/window.xml')
 xml=adb('exec-out','cat','/sdcard/window.xml');(out/(name+'.xml')).write_bytes(xml);return ET.fromstring(xml)
def keyboard_closed():
 info=adb('shell','dumpsys','input_method').decode()
 assert not re.search(r'(?:mInputShown|isInputViewShown|mIsInputViewShown)\s*=\s*true',info),'Keyboard unexpectedly shown'
def find(value,attr='text',scroll=False):
 for i in range(10 if scroll else 1):
  tree=dump();nodes=[n for n in tree.iter() if n.attrib.get(attr,'').casefold()==value.casefold()]
  if nodes:return nodes[0]
  adb('shell','input','swipe','540','1800','540','650','450');time.sleep(.3)
 raise AssertionError('Missing '+value)
def tap(node):
 x1,y1,x2,y2=map(int,re.findall(r'\d+',node.attrib['bounds']))
 adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2));time.sleep(.4);keyboard_closed()
def tap_text(value,scroll=False):tap(find(value,scroll=scroll))
def tap_choice(value,scroll=False):tap(find(value,'content-desc',scroll))
def capture(name,expected):
 time.sleep(.4);tree=dump(name);assert any(expected in n.attrib.get('text','') for n in tree.iter()),(name,expected)
 keyboard_closed();(out/(name+'.png')).write_bytes(adb('exec-out','screencap','-p'))
def launch():
 adb('shell','am','force-stop','com.hareskhan.parkinsonvoicepoc');adb('shell','am','start','-n','com.hareskhan.parkinsonvoicepoc/.MainActivity');time.sleep(1)
adb('shell','wm','size','1080x2400');adb('shell','wm','density','420');launch()
capture('phone-home-empty','Set up medication');tap_text('Meds');tap_text('Add medication')
capture('phone-setup-medication','Which medication');tap_choice('A–F')
tap_choice('Amantadine\namantadine',True)
capture('phone-amantadine-strength','Strength on label')
assert 'ingredients' not in ET.tostring(dump(),encoding='unicode').lower()
tap_choice('Strength on label: Choose');tap_text('100')
capture('phone-amantadine-selected','Selected: 100 mg')
launch();tap_text('Meds');tap_text('Continue guided setup',True)
capture('phone-amantadine-restored','Selected: 100 mg');tap_choice('Back');tap_choice('A–F')
tap_choice('Crexont\ncarbidopa / levodopa extended-release capsules',True)
capture('phone-setup-strength','Which strength');tap_choice('70 / 280 mg')
capture('phone-setup-amount','How many capsules');tap_choice('2 capsules',True)
capture('phone-setup-frequency','How often');tap_choice('Once a day')
capture('phone-setup-times','Do you use fixed times?');tap_choice('Dose 1: Choose time')
capture('phone-time-picker','Choose planned time');tap_text('Use this time');tap_choice('Use these times',True)
capture('phone-setup-review','Does this look right?')
# Review remains editable by taps, and an unfinished setup survives a process restart.
launch();tap_text('Meds');tap_text('Continue guided setup',True)
capture('phone-restored-review','Does this look right?');tap_choice('Each dose\n2 capsules')
tap_choice('2 capsules',True);capture('phone-review-after-edit','Does this look right?');tap_choice('Save medication',True)
capture('phone-medication-saved','2 capsules');tap_text('Home');capture('phone-home-plan','12:00')
tap_text('Log a dose');tap_text('Use current time',True);tap_text('Save entry',True);tap_text('History');capture('phone-history-dose','2 capsules')
launch();tap_text('Meds');capture('phone-profile-after-restart','70 / 280 mg')
adb('shell','wm','size','1800x2200');adb('shell','wm','density','320');launch()
capture('unfolded-home','Log a dose');tap_text('Meds');capture('unfolded-medications','2 capsules')
# Opening existing setup is also guided, without a text form.
tap(find('Crexont. 70 / 280 mg · 2 capsules\nOnce a day','content-desc'))
tap_text('Review or change setup');capture('unfolded-setup-review','Does this look right?')
tap_text('History');capture('unfolded-history','2 capsules');tap_text('Voice');capture('unfolded-voice','Ready to listen.')
print('Tap-only setup, clock selection, editable review, draft restore, persistence and dose logging passed; keyboard stayed closed.')
