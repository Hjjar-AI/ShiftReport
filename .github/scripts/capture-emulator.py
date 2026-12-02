"""Capture startup/demo on an owned hosted AVD; no instrumentation suite invocation."""

import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import struct
import sys
import subprocess
import tempfile
import time
import xml.etree.ElementTree as ET
import zlib

ROOT = Path(__file__).resolve().parents[2]
OUTPUT = ROOT / 'ci-output/emulator'
SERIAL = 'emulator-5554'
PACKAGE = 'com.hos.rushdpatients'


def adb(*arguments, check=True, timeout=30, input=None):
    # Classify only reviewed verbs/errors; paths and arbitrary device output may
    # contain private values and must never enter a public failure summary.
    operation = arguments[0] if arguments and arguments[0] in (
        'shell', 'exec-out', 'emu', 'install', 'pull', 'uninstall', 'logcat', 'get-state') else 'other'
    if operation == 'shell' and len(arguments) > 1 and arguments[1] in (
            'getprop', 'pm', 'am', 'dumpsys', 'settings', 'svc', 'cmd', 'input', 'uiautomator'):
        operation += '/' + arguments[1]
    try:
        result = subprocess.run(['adb', '-s', SERIAL, *arguments], capture_output=True,
                                timeout=timeout, check=False, input=input)
    except subprocess.TimeoutExpired as error:
        if not check:
            raise  # Instrumentation retains partial terminal results on timeout.
        raise EvidenceError('ADB ' + operation + ' timed out') from error
    if check and result.returncode:
        diagnostic = result.stderr.lower()
        reason = next((name for token, name in (
            (b'device offline', 'device offline'),
            (b'device not found', 'device not found'),
            (b'no devices/emulators found', 'device not found'),
            (b'closed', 'transport closed'),
            (b'protocol fault', 'transport protocol error'),
            (b'permission denied', 'permission denied'),
            (b'no such file or directory', 'file missing'),
        ) if token in diagnostic), 'details withheld')
        raise EvidenceError(f'ADB {operation} failed (exit {result.returncode}; {reason})')
    return result


class EvidenceError(RuntimeError):
    """A reviewed diagnostic reason safe for the dummy hosted-device report."""


def drawer_diagnostics(raw):
    """Keep only fixed drawer phases/enums and numeric geometry, never UI text."""
    number = rb'(?:-?(?:\d+(?:\.\d+)?(?:E[+-]?\d+)?|Infinity)|NaN)'
    state = (rb'drawer_state phase=(?:initialize_before|initialize_after|resize|open_before|open_after|close_before|close_after)'
             + rb' offset=' + number + rb' width=' + number + rb' closed=' + number
             + rb' open=' + number + rb' current=[01] target=[01] anchors=\d+')
    geometry = (rb'drawer_geometry drawerLeft=' + number + rb' drawerRight=' + number
                + rb' scrimLeft=' + number + rb' scrimRight=' + number)
    probe = rb'drawer_probe nanBits=-?\d+ finiteBits=-?\d+ expectedBits=-?\d+'
    return b'\n'.join(line for line in raw.splitlines()
                      if re.fullmatch(state, line) or re.fullmatch(geometry, line)
                      or re.fullmatch(probe, line)) + b'\n'


def failure_reason(error):
    return str(error) if isinstance(error, EvidenceError) else type(error).__name__ + ': details withheld'


def listed_users(details):
    # Legacy ADB shell (API <=23) converts LF to CRLF. Parse logical lines so
    # carriage returns cannot make a valid owner record disappear at `$`.
    users = []
    for line in details.splitlines():
        match = re.fullmatch(r'UserInfo\{(\d+):[^\r\n]*\}([^\r\n]*)', line.strip())
        if match:
            users.append({'id': match[1], 'running': match[2].strip() == 'running'})
    return users


def sole_running_owner(details):
    # Android 6 Am.java has no get-current-user. Pm.java lists every user and
    # its running state; exactly one registered/running user proves user 0.
    # https://android.googlesource.com/platform/frameworks/base/+/android-6.0.1_r1/cmds/pm/src/com/android/commands/pm/Pm.java
    users = listed_users(details)
    lines = [line.strip() for line in details.splitlines() if line.strip()]
    if len(lines) != 2 or lines[0] != 'Users:' or users != [{'id': '0', 'running': True}]:
        raise EvidenceError('Android 6 requires user 0 as the sole registered running user')
    return '0'


def settled_transport(observations):
    # Read-only readiness probes before ownership checks/mutations. Never retry
    # installation, instrumentation, or a failed case; never restart the server.
    deadline = time.monotonic() + 20
    observations['transport'] = []
    settled = 0
    while time.monotonic() < deadline:
        sample = {}
        observations['transport'].append(sample)
        for field, command, expected in (
                ('state', ('get-state',), b'device'),
                ('boot', ('shell', 'getprop', 'sys.boot_completed'), b'1')):
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                raise EvidenceError('Owned emulator transport/boot did not settle within 20 seconds')
            try:
                result = adb(*command, check=False, timeout=min(5, remaining))
                sample[field + 'ExitCode'] = result.returncode
                sample[field + 'Ready'] = result.returncode == 0 and result.stdout.strip() == expected
            except subprocess.TimeoutExpired:
                sample.update({field + 'ExitCode': None, field + 'Ready': False})
        ready = sample['stateReady'] and sample['bootReady']
        settled = settled + 1 if ready else 0
        if settled == 2:
            return
        time.sleep(min(0.5, max(0, deadline - time.monotonic())))
    raise EvidenceError('Owned emulator transport/boot did not settle within 20 seconds')


def owned_device(output=OUTPUT):
    if (os.environ.get('GITHUB_ACTIONS') != 'true'
            or os.environ.get('RUNNER_ENVIRONMENT') != 'github-hosted'):
        raise EvidenceError('Refusing a local or non-hosted device')
    output.mkdir(parents=True, exist_ok=True)
    observations = dict(serial=SERIAL, expectedApi=os.environ['CI_EXPECTED_API'],
                        expectedAvd=os.environ['CI_AVD_NAME'])
    try:
        settled_transport(observations)
        observations['qemu'] = adb('shell', 'getprop', 'ro.kernel.qemu').stdout.decode().strip()
        observations['api'] = adb('shell', 'getprop', 'ro.build.version.sdk').stdout.decode().strip()
        avd = adb('emu', 'avd', 'name').stdout.decode().splitlines()
        observations['avd'] = avd[0].strip() if avd else ''
        if observations['api'] == '23':
            observations['userProof'] = 'sole-registered-running-user'
            user_text = adb('shell', 'pm', 'list', 'users').stdout.decode()
            observations['registeredUsers'] = listed_users(user_text)
            observations['userOutputLines'] = len([line for line in user_text.splitlines() if line.strip()])
            observations['legacyCarriageReturns'] = '\r' in user_text
            observations['user'] = sole_running_owner(user_text)
        else:
            observations['userProof'] = 'activity-manager-current-user'
            observations['user'] = adb('shell', 'am', 'get-current-user').stdout.decode().strip()
        if (observations['qemu'] != '1' or observations['user'] != '0'
                or observations['api'] != observations['expectedApi']
                or observations['avd'] != observations['expectedAvd']):
            raise EvidenceError('Owned AVD identity mismatch')
        observations['verified'] = True
    except Exception as error:
        observations['verified'] = False
        observations['failure'] = failure_reason(error)
        raise
    finally:
        (output / 'ownership.json').write_text(json.dumps(observations, indent=2) + '\n')


def installation_identity(details):
    values = {}
    # Android 15 Settings.dumpPackageLPr prints appId; older releases print userId.
    # User 0 is independently proved above, so both describe that user's app UID.
    # https://android.googlesource.com/platform/frameworks/base/+/android-15.0.0_r1/services/core/java/com/android/server/pm/Settings.java
    fields = {'userId': r'(?:userId|appId)', 'codePath': 'codePath',
              'firstInstallTime': 'firstInstallTime', 'lastUpdateTime': 'lastUpdateTime'}
    for key, expression in fields.items():
        matches = set(value.strip() for value in re.findall(
            r'^[ \t]*' + expression + r'=([^\r\n]+)', details, re.M))
        if len(matches) != 1:
            raise EvidenceError('Missing/ambiguous installed package identity field: ' + key)
        values[key] = matches.pop()
    if (not values['userId'].isdigit() or not 10000 <= int(values['userId']) < 100000
            or not values['codePath'].startswith('/data/app/')):
        raise EvidenceError('Unexpected installed identity')
    return values


def identity(package=PACKAGE):
    details = adb('shell', 'dumpsys', 'package', package).stdout.decode()
    return installation_identity(details)


def screenshot(output, name):
    data = adb('exec-out', 'screencap', '-p').stdout
    if not data.startswith(b'\x89PNG\r\n\x1a\n'):
        raise EvidenceError('Missing/invalid PNG evidence')
    (output / f'{name}.png').write_bytes(data)
    return data


def text_pixel_evidence(png, bounds):
    """Require actual heading ink, independently of accessibility layout bounds."""
    offset, compressed, header = 8, bytearray(), None
    while offset + 12 <= len(png):
        length = struct.unpack_from('>I', png, offset)[0]
        kind = png[offset + 4:offset + 8]
        payload = png[offset + 8:offset + 8 + length]
        if kind == b'IHDR':
            header = struct.unpack('>IIBBBBB', payload)
        elif kind == b'IDAT':
            compressed.extend(payload)
        offset += length + 12
    if header is None:
        raise EvidenceError('Screenshot has no pixel header')
    width, height, depth, color, compression, filtering, interlace = header
    if (depth != 8 or color not in (2, 6) or compression or filtering or interlace
            or not 0 < width <= 8192 or not 0 < height <= 8192
            or not 0 <= bounds['left'] < bounds['right'] <= width
            or not 0 <= bounds['top'] < bounds['bottom'] <= height):
        raise EvidenceError('Unsupported screenshot pixels or heading bounds')
    channels = 4 if color == 6 else 3
    stride = width * channels
    raw = zlib.decompress(compressed)
    if len(raw) != (stride + 1) * height:
        raise EvidenceError('Screenshot pixel data is incomplete')
    previous, histogram = bytearray(stride), [0] * 16
    for y in range(bounds['bottom']):
        start = y * (stride + 1)
        filter_kind = raw[start]
        row = bytearray(raw[start + 1:start + 1 + stride])
        if filter_kind not in range(5):
            raise EvidenceError('Unsupported screenshot row filter')
        if filter_kind:
            for i in range(stride):
                left = row[i - channels] if i >= channels else 0
                up = previous[i]
                upper_left = previous[i - channels] if i >= channels else 0
                if filter_kind == 1:
                    predictor = left
                elif filter_kind == 2:
                    predictor = up
                elif filter_kind == 3:
                    predictor = (left + up) // 2
                else:
                    estimate = left + up - upper_left
                    distances = (abs(estimate - left), abs(estimate - up), abs(estimate - upper_left))
                    predictor = (left, up, upper_left)[distances.index(min(distances))]
                row[i] = (row[i] + predictor) & 255
        if y >= bounds['top']:
            for x in range(bounds['left'], bounds['right']):
                pixel = row[x * channels:(x + 1) * channels]
                if channels == 3 or pixel[3] >= 128:
                    luminance = (54 * pixel[0] + 183 * pixel[1] + 19 * pixel[2]) >> 8
                    histogram[luminance // 16] += 1
        previous = row
    pixels = (bounds['right'] - bounds['left']) * (bounds['bottom'] - bounds['top'])
    background = max(range(16), key=lambda band: histogram[band])
    ink = sum(count for band, count in enumerate(histogram) if abs(band - background) >= 3)
    if ink < max(12, pixels // 200):
        raise EvidenceError('Demo heading is laid out but missing from screenshot pixels')
    return dict(sampledPixels=pixels, contrastPixels=ink, backgroundLuminanceBand=background)


def wait_for_text_pixels(output, name, bounds, report):
    """Observe the same screen until pixels settle; never relaunch or retry a case."""
    observations = []
    report['fontScaleEvidence'][name + 'Visibility'] = observations
    started = time.monotonic()
    while time.monotonic() - started < 45:
        raw, tree = hierarchy()
        (output / (name + '-visibility.xml')).write_bytes(raw)
        resource_ids = {node.get('resource-id', '').rsplit('/', 1)[-1] for node in tree.iter('node')}
        states = sorted(resource_ids.intersection(
            ('ward_render_ready', 'ward_waiting_offset', 'ward_restoring_drawer')))
        data = screenshot(output, name)
        observed = dict(elapsedSeconds=round(time.monotonic() - started, 2), wardStates=states)
        observations.append(observed)
        try:
            evidence = text_pixel_evidence(data, bounds)
            observed.update(visible=True, **evidence)
            return evidence
        except EvidenceError as error:
            if str(error) != 'Demo heading is laid out but missing from screenshot pixels':
                raise
            observed['visible'] = False
            if len(observations) == 1:
                (output / (name + '-before-visible.png')).write_bytes(data)
        time.sleep(1)
    raise EvidenceError('Demo heading did not become visible within 45 seconds')


def hierarchy():
    # A fresh, owned AVD contains no account/server configuration or credentials.
    adb('shell', 'uiautomator', 'dump', '/sdcard/shiftreport-ci-window.xml')
    raw = adb('exec-out', 'cat', '/sdcard/shiftreport-ci-window.xml').stdout
    return raw, ET.fromstring(raw)


def labels(key):
    found = set()
    for path in (ROOT / 'android/app/src/main/res').glob('values*/strings*.xml'):
        for node in ET.parse(path).getroot().findall('string'):
            if node.get('name') == key:
                found.add(''.join(node.itertext()).strip('"'))
    if not found:
        raise EvidenceError('Missing current resource label')
    return found


def quickstep_anr_button(tree):
    titles = {"Quickstep isn't responding", 'Quickstep isn’t responding'}
    bidi_marks = str.maketrans('', '', '\u200e\u200f\u2066\u2067\u2068\u2069')
    if not any(
            node.get('package') == 'android' and node.get('text', '').translate(bidi_marks) in titles
            for node in tree.iter('node')):
        return None
    buttons = [node for node in tree.iter('node') if node.get('package') == 'android'
               and node.get('resource-id') == 'android:id/aerr_close'
               and node.get('text') == 'Close app' and node.get('enabled') == 'true'
               and node.get('clickable') == 'true']
    if len(buttons) != 1:
        raise EvidenceError('Quickstep ANR close action is missing or ambiguous')
    return buttons[0]


def close_quickstep_anr(tree, output, report):
    # Only the exact stock-launcher ANR seen on the owned API35 image. App
    # crashes/ANRs and unknown dialogs remain failures; never restart the app.
    if report['api'] != '35' or quickstep_anr_button(tree) is None:
        return False
    if report.get('systemDialogs'):
        raise EvidenceError('Quickstep ANR recurred; capture environment is not stable')
    owned_device(output)
    if identity(report['package']) != report['installation']:
        raise EvidenceError('Installation identity changed before system-dialog handling')
    screenshot(output, 'quickstep-anr')
    _, current = hierarchy()
    button = quickstep_anr_button(current)
    if button is None:
        report['systemDialogs'] = [dict(kind='Quickstep ANR', action='disappeared before input',
                                      phase=report['phase'])]
        return True
    bounds = text_bounds(button)
    report['systemDialogs'] = [dict(kind='Quickstep ANR', action='close launcher',
                                  phase=report['phase'])]
    adb('shell', 'input', 'tap', str((bounds['left'] + bounds['right']) // 2),
        str((bounds['top'] + bounds['bottom']) // 2))
    return True


def wait_for(package, label_values, contains=False, node_class=None, *, capture_context=None):
    deadline = time.monotonic() + 45
    while time.monotonic() < deadline:
        raw, tree = hierarchy()
        if capture_context is not None and close_quickstep_anr(tree, *capture_context):
            time.sleep(0.5)
            continue
        for node in tree.iter('node'):
            text = node.get('text', '')
            if (node.get('package') == package
                    and (node_class is None or node.get('class') == node_class) and any(
                    (label in text if contains else label == text) for label in label_values)):
                return raw, node
        time.sleep(1)
    raise EvidenceError('Expected startup/demo content not observed; no pass claimed')


def disable_network_radios(report):
    started = time.monotonic()
    deadline = started + 30
    modern = int(report['api']) >= 35
    expected = dict(wifi_on='0', mobile_data='0')
    commands = [('svc', 'wifi', 'disable'), ('svc', 'data', 'disable')]
    if int(report['api']) in (29, 34):
        commands.append(('settings', 'put', 'global', 'mobile_data', '0'))
    if modern:
        # A telephony disable request alone can leave mobile_data=1 on this
        # image. Request airplane mode through ConnectivityService (which also
        # broadcasts the change), and explicitly disable the persisted data
        # preference. Never accept enabled mobile data as an offline result.
        commands.insert(0, ('cmd', 'connectivity', 'airplane-mode', 'enable'))
        commands.append(('settings', 'put', 'global', 'mobile_data', '0'))
        expected['airplane_mode_on'] = '1'
    report['networkControl'] = 'api35-airplane-service-and-data-preference' if modern else 'legacy-radio-services'
    report['networkObservations'] = []
    report['networkDisableRequests'] = []
    next_request = started
    settled = 0
    while time.monotonic() < deadline:
        if time.monotonic() >= next_request:
            report['networkDisableRequests'].append(round((time.monotonic() - started) * 1000))
            for command in commands:
                remaining = deadline - time.monotonic()
                if remaining <= 0:
                    raise EvidenceError('Network radios did not settle off within 30 seconds')
                adb('shell', *command, timeout=min(5, remaining))
            next_request = time.monotonic() + 5
        state = {}
        for key in expected:
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                raise EvidenceError('Network radios did not settle off within 30 seconds')
            value = adb('shell', 'settings', 'get', 'global', key,
                        timeout=min(5, remaining)).stdout.decode().strip()
            state[key] = value if value in ('0', '1', 'null') else 'unexpected'
        report['network'] = state
        report['networkObservations'].append(dict(
            elapsedMillis=round((time.monotonic() - started) * 1000), **state))
        settled = settled + 1 if state == expected else 0
        if settled == 2:
            return
        time.sleep(min(0.5, max(0, deadline - time.monotonic())))
    raise EvidenceError('Network radios did not settle off within 30 seconds')


def text_bounds(node):
    match = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds', ''))
    if match is None:
        raise EvidenceError('Missing rendered text bounds')
    left, top, right, bottom = map(int, match.groups())
    if right <= left or bottom <= top:
        raise EvidenceError('Empty rendered text bounds')
    return dict(left=left, top=top, right=right, bottom=bottom,
                width=right - left, height=bottom - top)


def verified_build_apk(kind):
    if (kind not in ('debug', 'demo', 'instrumentation', 'release')
            or os.environ.get('GITHUB_ACTIONS') != 'true'
            or os.environ.get('RUNNER_ENVIRONMENT') != 'github-hosted'):
        raise EvidenceError('Reviewed hosted APK input required')
    directory = ROOT / f'ci-output/{kind}-apk'
    packages = list(directory.glob('*.apk'))
    if len(packages) != 1 or packages[0].is_symlink():
        raise EvidenceError('Expected exactly one regular APK input')
    apk = packages[0]
    for name in ('build-info.json', 'SHA256SUMS.txt'):
        if (directory / name).is_symlink() or not (directory / name).is_file():
            raise EvidenceError('Regular APK provenance/checksum required')
    receipt = json.loads((directory / 'build-info.json').read_text())
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    expected = dict(operation=kind + '-apk', sourceCommit=os.environ['GITHUB_SHA'],
                    run=os.environ['GITHUB_RUN_ID'], attempt=os.environ['GITHUB_RUN_ATTEMPT'],
                    apk=apk.name, sha256=digest,
                    versionProperties=(ROOT / 'android/gradle/app-version.properties').read_text().strip(),
                    demoMinified=os.environ.get('CI_DEMO_MINIFICATION', 'enabled') == 'enabled' if kind == 'demo' else None)
    if os.environ.get('CI_DEMO_MINIFICATION', 'enabled') not in ('enabled', 'disabled'):
        raise EvidenceError('Unknown Demo minification mode')
    if receipt != expected or (directory / 'SHA256SUMS.txt').read_text().splitlines() != [f'{digest}  {apk.name}']:
        raise EvidenceError('APK source/run/attempt/version/checksum provenance mismatch')
    return apk


def font_observation(report):
    result = adb('shell', 'settings', 'get', 'system', 'font_scale', check=False, timeout=5)
    value = result.stdout.decode(errors='replace').strip()
    numeric = re.fullmatch(r'[0-9]+(?:\.[0-9]+)?', value)
    observation = dict(provider=value if value == 'null' or numeric else 'unexpected',
                       providerExitCode=result.returncode)
    if report['api'] == '23':
        # Android 6 prints its effective global Configuration in this dump.
        # Retain only the font number, never the activity/process dump itself.
        result = adb('shell', 'dumpsys', 'activity', 'processes', check=False, timeout=5)
        scales = set(re.findall(rb'^\s*mConfiguration: \{([0-9]+(?:\.[0-9]+)?)\s',
                                result.stdout, re.M))
        observation.update(configurationExitCode=result.returncode,
                           configurationValues=len(scales),
                           effectiveScale=float(next(iter(scales))) if len(scales) == 1 else None)
    return observation


def select_android6_font(scale):
    adb('shell', 'am', 'start', '-W', '-a', 'android.settings.DISPLAY_SETTINGS')
    _, row = wait_for('com.android.settings', {'Font size'})
    bounds = text_bounds(row)
    adb('shell', 'input', 'tap', str((bounds['left'] + bounds['right']) // 2),
        str((bounds['top'] + bounds['bottom']) // 2))
    _, option = wait_for('com.android.settings', {'Normal' if scale == '1.0' else 'Huge'},
                         node_class='android.widget.CheckedTextView')
    bounds = text_bounds(option)
    adb('shell', 'input', 'tap', str((bounds['left'] + bounds['right']) // 2),
        str((bounds['top'] + bounds['bottom']) // 2))
    wait_for('com.android.settings', {'Font size'})


def set_font_scale(scale, report):
    if scale not in ('1.0', '1.3'):
        raise EvidenceError('Unreviewed capture font scale')
    legacy = report['api'] == '23'
    request = dict(scale=scale, method='android6-display-settings' if legacy else 'settings-provider',
                   observations=[], applied=False)
    report.setdefault('fontScaleRequests', []).append(request)
    if legacy:
        owned_device()
        before = font_observation(report)
        request['before'] = before
        # Selecting the existing default may make no persistent change on Android 6.
        # Force a different configuration first, then select the requested value.
        alternate = '1.3' if scale == '1.0' else '1.0'
        select_android6_font(alternate)
        select_android6_font(scale)
    else:
        adb('shell', 'settings', 'put', 'system', 'font_scale', scale)
    deadline = time.monotonic() + 15
    settled = 0
    while time.monotonic() < deadline:
        observed = font_observation(report)
        request['observations'].append(observed)
        value = observed['provider']
        numeric_matches = (re.fullmatch(r'[0-9]+(?:\.[0-9]+)?', value) is not None
                           and float(value) == float(scale))
        provider_matches = observed['providerExitCode'] == 0 and (
            numeric_matches or legacy and value == 'null')
        effective_matches = (not legacy or observed.get('configurationExitCode') == 0
                             and observed.get('effectiveScale') == float(scale))
        settled = settled + 1 if provider_matches and effective_matches else 0
        if settled == 2:
            request['applied'] = True
            if legacy:
                adb('shell', 'input', 'keyevent', 'KEYCODE_BACK')
            return
        time.sleep(0.5)
    raise EvidenceError('Requested capture font configuration did not settle')


def application_process(package, report):
    legacy = report['api'] == '23'
    result = adb('shell', 'ps' if legacy else 'pidof', *([] if legacy else [package]), check=False)
    observation = dict(method='android6-ps-exact-name' if legacy else 'pidof',
                       exitCode=result.returncode, pids=[])
    report.setdefault('processObservations', []).append(observation)
    if legacy:
        lines = result.stdout.decode(errors='replace').splitlines()
        headers = [line.split() for line in lines if line.split()[:1] == ['USER']
                   and 'PID' in line.split() and line.split()[-1:] == ['NAME']]
        valid = len(headers) == 1
        header = headers[0] if valid else []
        observation['formatRecognized'] = valid
        if valid:
            index = header.index('PID')
            for line in lines:
                fields = line.split()
                if len(fields) > index and fields[-1] == package and fields[index].isdigit():
                    observation['pids'].append(int(fields[index]))
    else:
        value = result.stdout.strip()
        if re.fullmatch(rb'[0-9]+(?:\s+[0-9]+)*', value):
            observation['pids'] = [int(pid) for pid in value.split()]
    if result.returncode or len(observation['pids']) != 1:
        raise EvidenceError('Expected one release application process; numeric observations retained')
    pid = observation['pids'][0]
    command = adb('exec-out', 'cat', f'/proc/{pid}/cmdline', check=False)
    observation['commandMatches'] = command.returncode == 0 and command.stdout.split(b'\0')[0] == package.encode()
    if not observation['commandMatches']:
        raise EvidenceError('Release process command identity unconfirmed')
    return pid


def wait_for_text_geometry(package, text, evidence, normal=None):
    deadline = time.monotonic() + 45
    previous = None
    while time.monotonic() < deadline:
        raw, tree = hierarchy()
        evidence.write_bytes(raw)
        matches = [node for node in tree.iter('node')
                   if node.get('package') == package and node.get('text') == text]
        if len(matches) == 1:
            bounds = text_bounds(matches[0])
            # A system setting alone does not prove the app has applied larger text.
            enlarged = normal is None or all(bounds[key] >= normal[key] * 1.15
                                              for key in ('width', 'height'))
            if enlarged and bounds == previous:
                return bounds
            previous = bounds if enlarged else None
        else:
            previous = None
        time.sleep(1)
    raise EvidenceError('Rendered demo text geometry did not settle at the requested scale')


def require_closed_drawer(package):
    deadline = time.monotonic() + 15
    while time.monotonic() < deadline:
        _, tree = hierarchy()
        if not any(node.get('package') == package
                   and node.get('text') in labels('drawer_settings_administration')
                   for node in tree.iter('node')):
            return
        time.sleep(.5)
    raise EvidenceError('Demo drawer unexpectedly visible')


def main(kind=None):
    started_at = time.monotonic()
    if kind is None:
        kind = os.environ.get('CI_CAPTURE_KIND', 'debug')
    if kind not in ('debug', 'demo', 'release'):
        raise EvidenceError('Unknown capture build type')
    package = PACKAGE + '.demo' if kind == 'demo' else PACKAGE
    activity = PACKAGE + ('.DemoActivity' if kind == 'demo' else '.MainActivity')
    output = OUTPUT / kind
    output.mkdir(parents=True, exist_ok=True)
    report = dict(api=os.environ['CI_EXPECTED_API'], avd=os.environ['CI_AVD_NAME'], serial=SERIAL,
                  package=package, sourceCommit=os.environ['GITHUB_SHA'], run=os.environ['GITHUB_RUN_ID'],
                  attempt=os.environ['GITHUB_RUN_ATTEMPT'], kind=kind,
                  phase='owned AVD verification', captures=[], cleanupErrors=[])
    ownership_verified = False
    installed = None
    installation_started = False
    recorder = None
    recorder_log = None
    signing_workspace = None
    remote = f'/sdcard/shiftreport-ci-{kind}-{os.environ["GITHUB_RUN_ID"]}-{os.environ["GITHUB_RUN_ATTEMPT"]}.mp4'
    try:
        owned_device(output)
        ownership_verified = True
        report['phase'] = 'prepare verified APK'
        probe = adb('shell', 'pm', 'path', package, check=False)
        if probe.returncode not in (0, 1) or probe.stdout.strip() or probe.stderr.strip():
            raise EvidenceError('Existing package found; refusing replacement or data clearing')
        apk = verified_build_apk(kind)
        if kind == 'demo':
            receipt = json.loads((apk.parent / 'build-info.json').read_text())
            report['demoMinified'] = receipt.get('demoMinified', True)
        tools = Path(os.environ['ANDROID_HOME']) / 'build-tools/35.0.0'
        if kind == 'release':
            source_hash = hashlib.sha256(apk.read_bytes()).hexdigest()
            inspection = json.loads((ROOT / 'ci-output/release-apk/inspection.json').read_text())
            if inspection['apkSha256'] != source_hash or inspection['sourceCommit'] != os.environ['GITHUB_SHA']:
                raise EvidenceError('Inspected release provenance mismatch')
            report['unsignedSourceSha256'] = source_hash
            # This throwaway signer is used only on this fresh hosted AVD. It is
            # never exported as a production distribution or a permanent identity.
            signing_workspace = tempfile.TemporaryDirectory(prefix='shiftreport-release-smoke-', dir=os.environ['RUNNER_TEMP'])
            work = Path(signing_workspace.name)
            work.chmod(0o700)
            key = work / 'throwaway.keystore'
            signed = work / 'release-smoke.apk'
            environment = dict(os.environ, CI_SMOKE_PASSWORD=secrets.token_urlsafe(32))
            subprocess.run(['keytool', '-genkeypair', '-keystore', str(key), '-alias', 'smoke',
                            '-storepass:env', 'CI_SMOKE_PASSWORD', '-keypass:env', 'CI_SMOKE_PASSWORD',
                            '-keyalg', 'RSA', '-keysize', '2048', '-validity', '2', '-dname', 'CN=ShiftReport CI smoke'],
                           env=environment, capture_output=True, check=True, timeout=60)
            key.chmod(0o600)
            subprocess.run([str(tools / 'apksigner'), 'sign', '--ks', str(key), '--ks-key-alias', 'smoke',
                            '--ks-pass', 'env:CI_SMOKE_PASSWORD', '--key-pass', 'env:CI_SMOKE_PASSWORD',
                            '--v4-signing-enabled', 'false', '--out', str(signed), str(apk)],
                           env=environment, capture_output=True, check=True, timeout=60)
            apk = signed
        report['apkSha256'] = hashlib.sha256(apk.read_bytes()).hexdigest()
        for executable, arguments in (
                ('aapt', ['dump', 'badging', str(apk)]),
                ('apksigner', ['verify', '--print-certs', str(apk)])):
            result = subprocess.run([str(tools / executable), *arguments], capture_output=True,
                                    text=True, check=True, timeout=30).stdout
            (output / f'apk-{executable}.txt').write_text(result)
            if executable == 'aapt' and not result.startswith(f"package: name='{package}' "):
                raise EvidenceError('Unexpected application package')
            if executable == 'aapt' and ('application-debuggable' in result) != (kind == 'debug'):
                raise EvidenceError('Unexpected packaged build type')
        report['phase'] = 'install verified APK'
        installation_started = True
        adb('install', '-t', str(apk), timeout=90)
        report['phase'] = 'inspect installed package identity'
        installed = identity(package)
        report['installation'] = installed
        report['phase'] = 'read installed APK path'
        installed_path = adb('shell', 'pm', 'path', package).stdout.decode().strip()
        if not installed_path.startswith('package:/data/app/') or '\n' in installed_path:
            raise EvidenceError('Unexpected installed APK path')
        copy = Path(os.environ['RUNNER_TEMP']) / 'shiftreport-installed.apk'
        report['phase'] = 'verify installed APK bytes'
        adb('pull', installed_path.removeprefix('package:'), str(copy))
        if hashlib.sha256(copy.read_bytes()).hexdigest() != report['apkSha256']:
            raise EvidenceError('Installed APK differs from verified artifact')
        report['installedBytesMatch'] = True
        report['phase'] = 'disable network radios'
        disable_network_radios(report)
        if kind == 'demo':
            report['phase'] = 'normal font configuration'
            set_font_scale('1.0', report)
        recorder_log = (output / 'recorder.log').open('wb')
        recorder = subprocess.Popen(['adb', '-s', SERIAL, 'shell', 'screenrecord', '--size', '360x640',
                                     '--bit-rate', '1000000', '--time-limit', '45', remote],
                                    stdout=recorder_log, stderr=subprocess.STDOUT)
        report['phase'] = 'startup'
        launch = adb('shell', 'am', 'start', '-W', '-n', f'{package}/{activity}')
        (output / 'launch.txt').write_bytes(launch.stdout + launch.stderr)
        if kind == 'demo':
            wait_for(package, labels('ui_demo_navigation_001'), contains=True,
                     capture_context=(output, report))
            # The fresh offline demo loads the fixed 50-patient fixture. Its short,
            # unconstrained heading exposes text growth without notice-line wrapping.
            headings = {label.replace('%1$s', '50')
                        for label in labels('ui_ward_navigation_chrome_001')}
            _, anchor = wait_for(package, headings)
            anchor_text = anchor.get('text')
            report['phase'] = 'normal demo text geometry'
            normal = wait_for_text_geometry(package, anchor_text, output / 'demo.xml')
            require_closed_drawer(package)
            report['fontScaleEvidence'] = dict(normalSetting='1.0', largeSetting='1.3',
                                               anchorText=anchor_text, normalBounds=normal)
            report['fontScaleEvidence']['normalPixels'] = wait_for_text_pixels(output, 'demo', normal, report)
            report['captures'].append('demo')
            normal_hash = hashlib.sha256((output / 'demo.png').read_bytes()).hexdigest()
            report['phase'] = 'large font configuration'
            set_font_scale('1.3', report)
            report['phase'] = 'large demo text geometry'
            # A fresh activity observes the new font configuration on API 23 too.
            # This is the verified disposable demo installation; no data is cleared.
            owned_device(output)
            if identity(package) != installed:
                raise EvidenceError('Installation identity changed before font-scale relaunch')
            adb('shell', 'am', 'force-stop', package)
            launch = adb('shell', 'am', 'start', '-W', '-n', f'{package}/{activity}')
            (output / 'launch-large-text.txt').write_bytes(launch.stdout + launch.stderr)
            large = wait_for_text_geometry(package, anchor_text, output / 'demo-large-text.xml', normal)
            require_closed_drawer(package)
            report['fontScaleEvidence'].update(largeBounds=large,
                widthRatio=round(large['width'] / normal['width'], 3),
                heightRatio=round(large['height'] / normal['height'], 3))
            report['fontScaleEvidence']['largePixels'] = wait_for_text_pixels(output, 'demo-large-text', large, report)
            large_hash = hashlib.sha256((output / 'demo-large-text.png').read_bytes()).hexdigest()
            report['fontScaleEvidence'].update(normalPngSha256=normal_hash,
                largePngSha256=large_hash, pngsDiffer=normal_hash != large_hash)
            if normal_hash == large_hash:
                raise EvidenceError('Large-text capture is identical to the normal capture')
            report['captures'].append('demo-large-text')
            if os.environ.get('CI_CASE_PROFILE', 'core') == 'extended':
                from demo_journeys import run as run_journeys
                run_journeys(sys.modules[__name__], package, output, report, anchor_text)
        else:
            raw, _ = wait_for(package, labels('ui_project_setup_screen_039'),
                              capture_context=(output, report))
            visible = {node.get('text') for node in ET.fromstring(raw).iter('node')
                       if node.get('package') == package}
            # These retired choices must stay absent; they have no production resources.
            retired_demo_labels = {'تجربة التطبيق', 'بدء التجربة'}
            if (not visible.intersection(labels('ui_project_setup_choices_003'))
                    or not visible.intersection(labels('ui_project_setup_choices_005'))
                    or visible.intersection(retired_demo_labels)):
                raise EvidenceError('Expected only clinical Join/Create choices with Join selected')
            (output / 'setup.xml').write_bytes(raw)
            screenshot(output, 'setup')
            report['captures'].append('setup')
        if kind == 'release':
            report['phase'] = 'release process identity'
            pid = application_process(package, report)
            report['phase'] = 'release process survival'
            for _ in range(3):
                time.sleep(10)
                if application_process(package, report) != pid:
                    raise EvidenceError('Minified release process exited/restarted during observation')
            report['releaseProcessSurvivalSeconds'] = 30
        report['phase'] = 'capture completed'
    except Exception as error:
        report['failure'] = failure_reason(error)
        if ownership_verified:
            try:
                screenshot(output, 'failure')
                log = adb('logcat', '-d', '-t', '1500', check=False)
                (output / 'failure-logcat.txt').write_bytes(log.stdout + log.stderr)
            except Exception:
                report['cleanupErrors'].append('Failure capture unavailable')
        raise
    finally:
        if recorder is not None:
            try:
                owned_device(output)
                for pid in adb('shell', 'pidof', 'screenrecord', check=False).stdout.decode().split():
                    if pid.isdigit():
                        command = adb('shell', 'cat', f'/proc/{pid}/cmdline', check=False).stdout
                        if b'screenrecord' in command and remote.encode() in command:
                            adb('shell', 'kill', '-INT', pid)
                recorder.wait(timeout=10)
                adb('pull', remote, str(output / 'startup.mp4'))
                if (output / 'startup.mp4').stat().st_size == 0:
                    raise EvidenceError('Empty recording')
                adb('shell', 'rm', '-f', remote)
            except Exception:
                report['cleanupErrors'].append('Recording missing/incomplete or recorder cleanup failed')
            finally:
                if recorder.poll() is None:
                    recorder.terminate()
                    try:
                        recorder.wait(timeout=5)
                    except subprocess.TimeoutExpired:
                        recorder.kill()
                        recorder.wait(timeout=5)
                recorder_log.close()
        if installed is not None:
            try:
                owned_device(output)
                if identity(package) != installed:
                    raise EvidenceError('Installation identity changed; refusing cleanup')
                if kind == 'demo':
                    try:
                        log = adb('logcat', '-d', '-v', 'raw', '-s', 'ShiftReportVerification:I', '*:S', check=False)
                        (output / 'drawer-diagnostic.txt').write_bytes(drawer_diagnostics(log.stdout))
                        report['drawerDiagnosticExitCode'] = log.returncode
                    except Exception:
                        report['drawerDiagnosticUnavailable'] = True
                adb('shell', 'am', 'force-stop', package)
                if kind == 'demo':
                    try:
                        set_font_scale('1.0', report)
                    except Exception:
                        report['cleanupErrors'].append('Normal font configuration reset unconfirmed')
                adb('uninstall', package)
                if adb('shell', 'pm', 'path', package, check=False).stdout.strip():
                    raise EvidenceError('Owned package cleanup not confirmed')
                report['ownedPackageCleanup'] = 'absent'
            except Exception:
                report['cleanupErrors'].append('Owned package cleanup unconfirmed')
        elif installation_started:
            report['cleanupErrors'].append('Installation outcome/identity unconfirmed; no uninstall attempted')
        if signing_workspace is not None:
            try:
                signing_workspace.cleanup()
            except OSError:
                report['cleanupErrors'].append('Throwaway signing workspace cleanup unconfirmed')
        report['elapsedSeconds'] = round(time.monotonic() - started_at, 3)
        (output / 'provenance.json').write_text(json.dumps(report, indent=2) + '\n')
        text = ('## Emulator visual capture\n\n' + f'{kind} build; API {report["api"]}; last phase: {report["phase"]}.\n'
                + f'Captured: {", ".join(report["captures"]) or "none"}. Failure: {report.get("failure", "none")}. '
                + f'Cleanup/capture limitations: {len(report["cleanupErrors"])}. '
                + f'Launcher-dialog observations: {len(report.get("systemDialogs", []))}.\n\n'
                'Startup/demo evidence only. No instrumentation suite, functional-regression, accessibility or human visual acceptance claim.\n'
                'Network radios were requested off; this is not packet-level network isolation proof.\n')
        (output / 'results.md').write_text(text)
        with Path(os.environ['GITHUB_STEP_SUMMARY']).open('a') as summary:
            summary.write(text)
    if report['cleanupErrors']:
        raise EvidenceError('Evidence/cleanup incomplete; inspect the retained report')


if __name__ == '__main__':
    main()
