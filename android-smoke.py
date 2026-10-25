import subprocess,pathlib,time,xml.etree.ElementTree as ET,re
out=pathlib.Path('ui-smoke');out.mkdir(exist_ok=True)
def adb(*args):return subprocess.check_output(['adb',*args])
def dump(name='current'):
 for attempt in range(8):
  adb('shell','rm','-f','/sdcard/window.xml')
  adb('shell','uiautomator','dump','/sdcard/window.xml')
  xml=adb('exec-out','cat','/sdcard/window.xml')
  try:
   parsed=ET.fromstring(xml)
   if parsed.tag != 'hierarchy':raise ET.ParseError('No UI hierarchy yet')
   (out/(name+'.xml')).write_bytes(xml);return parsed
  except ET.ParseError:
   time.sleep(.7)
 (out/'screen-dump-failure.png').write_bytes(adb('exec-out','screencap','-p'))
 (out/'screen-dump-logcat.txt').write_bytes(adb('logcat','-d','-t','300'))
 raise AssertionError('Android did not return a valid UI hierarchy after retries')
def keyboard_closed():
 info=adb('shell','dumpsys','input_method').decode()
 assert not re.search(r'(?:mInputShown|isInputViewShown|mIsInputViewShown)\s*=\s*true',info),'Keyboard unexpectedly shown'
def find(value,attr='text',scroll=False):
 for i in range(10 if scroll else 3):
  tree=dump();nodes=[n for n in tree.iter() if n.attrib.get(attr,'').casefold()==value.casefold()]
  if nodes:return nodes[0]
  if scroll:adb('shell','input','swipe','540','1800','540','650','450');time.sleep(.3)
  else:time.sleep(.5)
 raise AssertionError('Missing '+value)
def tap(node):
 x1,y1,x2,y2=map(int,re.findall(r'\d+',node.attrib['bounds']))
 adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2));time.sleep(.4);keyboard_closed()
def tap_text(value,scroll=False):
 targets={'Home':'Parkinson’s','Meds':'Medications','Day':'Daily log','History':'History','Voice':'Assistant'}
 if value not in targets:tap(find(value,scroll=scroll));return
 for attempt in range(3):
  tap(find(value,scroll=scroll))
  if any(n.attrib.get('text')==targets[value] for n in dump().iter()):return
  time.sleep(.7)
 raise AssertionError('Navigation did not open '+targets[value])
def tap_choice(value,scroll=False):tap(find(value,'content-desc',scroll))
def capture(name,expected):
 time.sleep(.4)
 for attempt in range(10):
  tree=dump(name)
  # The emulator launcher can ANR during boot; never suppress an ANR from our app.
  if any(n.attrib.get('text')=="Quickstep isn't responding" for n in tree.iter()):
   close=next((n for n in tree.iter() if n.attrib.get('text','').casefold()=='close app'),None)
   if close is not None:
    tap(close);adb('shell','am','start','-n','com.hareskhan.parkinsonvoicepoc/.MainActivity');continue
  if any(expected.casefold() in n.attrib.get('text','').casefold() for n in tree.iter()):break
  time.sleep(.5)
 else:raise AssertionError((name,expected))
 keyboard_closed();(out/(name+'.png')).write_bytes(adb('exec-out','screencap','-p'))
def launch():
 adb('shell','am','force-stop','com.hareskhan.parkinsonvoicepoc');adb('shell','am','start','-n','com.hareskhan.parkinsonvoicepoc/.MainActivity');time.sleep(1)
adb('shell','wm','size','1080x2400');adb('shell','wm','density','420');launch()
capture('phone-home-empty','Set up medication');tap_text('Meds');tap_text('Add medication')
capture('phone-setup-medication','Which medication');tap_choice('A–F')
tap_choice('Amantadine\namantadine',True)
capture('phone-amantadine-strength','100 mg · capsule')
tree=ET.tostring(dump(),encoding='unicode').lower()
assert 'ingredients' not in tree and 'label value' not in tree and 'units:' not in tree
assert '1000 mg' not in tree and '0.125 mg' not in tree
tap_choice('100 mg · capsule');capture('phone-amantadine-capsules','How many capsules')
tap_choice('2 capsules',True);tap_choice('Back',True);tap_choice('Back',True)
tap_choice('50 mg / 5 mL · liquid');capture('phone-amantadine-liquid','Unit: mL')
# Switching from capsules to liquid must clear the old amount.
assert '2 capsules' not in ET.tostring(dump(),encoding='unicode')
launch();tap_text('Meds');tap_text('Continue guided setup',True)
capture('phone-amantadine-restored','Unit: mL');tap_choice('Back',True)
tap_choice('100 mg · tablet');capture('phone-amantadine-tablets','How many tablets')
tap_choice('Back',True);tap_choice('Back',True);tap_choice('A–F')
tap_choice('Crexont\ncarbidopa / levodopa extended-release capsules',True)
capture('phone-setup-strength','Which strength');tap_choice('70 / 280 mg')
capture('phone-setup-amount','How many capsules');tap_choice('2 capsules',True)
capture('phone-setup-frequency','How often');tap_choice('Once a day')
capture('phone-setup-times','Do you use fixed times?');tap_choice('Dose 1: Choose time')
capture('phone-time-picker','Choose planned time')
clock=ET.tostring(dump(),encoding='unicode')
assert 'RadialTimePickerView' in clock or 'android:id/hours' in clock, 'Analog clock picker missing'
assert 'NumberPicker' not in clock, 'Spinner picker still shown'
tap_text('Use this time');tap_choice('Use these times',True)
capture('phone-setup-review','Does this look right?')
# Review remains editable by taps, and an unfinished setup survives a process restart.
launch();tap_text('Meds');tap_text('Continue guided setup',True)
capture('phone-restored-review','Does this look right?');tap_choice('Each dose\n2 capsules')
tap_choice('2 capsules',True);capture('phone-review-after-edit','Does this look right?');tap_choice('Save medication',True)
capture('phone-medication-saved','2 capsules');tap_text('Home');capture('phone-home-plan','12:00')
tap_text('Log a dose');tap_text('12:00');tap_text('Use current time',True);tap_text('Save entry',True);tap_text('History');capture('phone-history-dose','2 capsules')
tap_text('Home');find('Completed today',scroll=True);capture('phone-completed-plan','Completed today')
launch();tap_text('Meds');capture('phone-profile-after-restart','70 / 280 mg')
# Local activity, sleep and meal logs are tap-only and survive restart.
tap_text('Day');tap_text('Record earlier activity or sleep',True);tap_text('Sleep / nap')
startnode=next(n for n in dump().iter() if n.attrib.get('text','').startswith('Start: '))
tap(startnode);tap_text('OK');capture('phone-earlier-sleep-clock','Choose time');tap_text('Use time');tap_text('Save')
tap_text('Start activity');tap_text('Walking')
capture('phone-activity-running','In progress');launch();tap_text('Day')
tap_text('Finish Walking',True);capture('phone-activity-finished','min')
tap_text('Going to sleep');tap_text('Nap');capture('phone-nap-running','In progress')
tap_text('Woke up · finish Nap',True);capture('phone-nap-finished','Nap')
tap_text('Log a meal');tap_text('Lunch');tap_text('Contains protein',True)
tap_text('Add protein grams',True);tap_text('Use grams');tap_text('Save')
launch();tap_text('Day');capture('phone-meal-restored','Lunch')
tap_text('Home');tap_text('Reminders',True);capture('phone-reminder-permissions','Notification permission: off')
tap_text('Done')
adb('shell','pm','grant','com.hareskhan.parkinsonvoicepoc','android.permission.POST_NOTIFICATIONS')
adb('shell','appops','set','com.hareskhan.parkinsonvoicepoc','SCHEDULE_EXACT_ALARM','allow')
launch()
disabled_alarms=adb('shell','dumpsys','alarm').decode()
assert not re.search(r'RTC_WAKEUP #\d+: Alarm\{[^\n]*com\.hareskhan\.parkinsonvoicepoc',disabled_alarms), 'Opted-out profiles scheduled an alarm'
tap_text('Home');tap_text('Reminders',True)
# Choose the saved medicine's reminder controls without depending on its random ID.
tap_text('Crexont\nDose alerts: off · Meals: off',True);tap_text('Dose alerts: OFF');tap_text('Meal reminders: After recorded taken dose',True);tap_text('Save')
tap_text('Reminders',True);find('Crexont\nDose alerts: on · Meals: after',scroll=True);capture('phone-reminders-enabled','Dose alerts: on')
adb('shell','input','swipe','540','700','540','1800','450');time.sleep(.4)
tap_text('Test alert in 1 minute',True);tap_text('Done')
adb('shell','input','keyevent','KEYCODE_HOME')
# Let AlarmManager deliver while our activity is in the background.
for attempt in range(18):
 time.sleep(5)
 notifications=adb('shell','dumpsys','notification','--noredact').decode()
 if 'This is a test. No medication has been recorded.' in notifications:break
else:raise AssertionError('Background alarm did not deliver')
(out/'notification-evidence.txt').write_text(notifications)
adb('shell','cmd','statusbar','expand-notifications');time.sleep(1)
capture('phone-background-alarm','Test reminder')
tap_text('Snooze…',True)
capture('phone-custom-snooze','Snooze reminder')
tap_text('60 minutes')
capture('phone-snooze-confirm','Only this reminder will be postponed.')
tap_text('Snooze')
alarms=adb('shell','dumpsys','alarm').decode();(out/'alarm-evidence.txt').write_text(alarms)
blocks=re.findall(r'(?ms)^    RTC_WAKEUP #\d+: Alarm\{[^\n]*com\.hareskhan\.parkinsonvoicepoc[^\n]*\n.*?(?=^    [A-Z_]+ #|\Z)',alarms)
now_ms=int(adb('shell','date','+%s').strip())*1000
assert any(3540000 <= int(re.search(r'origWhen[ =]+(\d{10,})',b).group(1))-now_ms <= 3605000 for b in blocks), 'No 60-minute snoozed alarm pending'
adb('shell','cmd','statusbar','collapse');time.sleep(1)
launch()
adb('shell','wm','size','1800x2200');adb('shell','wm','density','320');launch()
capture('unfolded-home','Log a dose');tap_text('Meds');capture('unfolded-medications','2 capsules')
# Opening existing setup is also guided, without a text form.
tap(find('Crexont. 70 / 280 mg · 2 capsules\nOnce a day','content-desc'))
tap_text('Review or change setup');capture('unfolded-setup-review','Does this look right?')
tap_text('History');capture('unfolded-history','2 capsules');tap_text('Voice');capture('unfolded-voice','Ready to listen.')
print('Tap-only setup, clock selection, editable review, draft restore, persistence and dose logging passed; keyboard stayed closed.')


