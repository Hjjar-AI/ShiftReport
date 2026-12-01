"""Read-only clinical journeys on a verified, disposable offline Demo installation."""

import time


def run(capture, package, output, report, heading):
    report['journeys'] = []

    def verified():
        capture.owned_device(output)
        if capture.identity(package) != report['installation']:
            raise capture.EvidenceError('Demo installation changed during visual journey')

    def locate(values, *, description=False, contains=False, scroll=False, first=False):
        for attempt in range(13 if scroll else 1):
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline:
                raw, tree = capture.hierarchy()
                matches = []
                for node in tree.iter('node'):
                    value = node.get('content-desc' if description else 'text', '')
                    if node.get('package') != package or not any(
                            label in value if contains else label == value for label in values):
                        continue
                    try:
                        bounds = capture.text_bounds(node)
                    except capture.EvidenceError:
                        continue
                    if bounds['width'] and bounds['height']:
                        matches.append((bounds['top'], bounds['left'], node))
                if matches:
                    if len(matches) != 1 and not first:
                        raise capture.EvidenceError('Ambiguous Demo journey control')
                    return raw, sorted(matches, key=lambda row: row[:2])[0][2]
                if scroll:
                    break
                time.sleep(.5)
            if not scroll or attempt == 12:
                break
            # Only the current owned Demo viewport; never a native file/provider dialog.
            _, root = capture.hierarchy()
            app = next((node for node in root.iter('node') if node.get('package') == package), None)
            if app is None:
                raise capture.EvidenceError('Demo foreground lost before scroll')
            bounds = capture.text_bounds(app)
            x = (bounds['left'] + bounds['right']) // 2
            start = bounds['top'] + bounds['height'] * 3 // 4
            end = bounds['top'] + bounds['height'] // 3
            # A restored Settings scroll can start below the appearance choices.
            # Search upward first, then traverse down, without changing settings.
            if attempt < 6:
                start, end = end, start
            capture.adb('shell', 'input', 'swipe', str(x), str(start), str(x), str(end), '350')
            time.sleep(.4)
        raise capture.EvidenceError('Demo journey control not reachable')

    def tap(key, **options):
        verified()
        _, node = locate(capture.labels(key), **options)
        if node.get('enabled') != 'true':
            raise capture.EvidenceError('Demo journey control is disabled')
        bounds = capture.text_bounds(node)
        capture.adb('shell', 'input', 'tap', str((bounds['left'] + bounds['right']) // 2),
                    str((bounds['top'] + bounds['bottom']) // 2))

    def scene(name, values=None, contains=False):
        verified()
        raw, node = locate(values or {heading}, contains=contains, first=contains)
        (output / (name + '.xml')).write_bytes(raw)
        bounds = capture.text_bounds(node)
        pixels = capture.wait_for_text_pixels(output, name, bounds, report)
        report['journeys'].append(dict(scene=name, bounds=bounds, pixels=pixels))

    def closed():
        capture.require_closed_drawer(package)

    def back():
        verified()
        capture.adb('shell', 'input', 'keyevent', 'KEYCODE_BACK')

    def settings():
        tap('ui_ward_navigation_chrome_004', description=True)
        _, tree = capture.hierarchy()
        if not any(node.get('text') in capture.labels('ui_ward_drawer_018')
                   for node in tree.iter('node')):
            tap('drawer_settings_administration', scroll=True)
        tap('ui_ward_drawer_018', scroll=True)
        scene('settings-entry-' + str(len(report['journeys'])), capture.labels('ui_settings'))

    closed()
    scene('journey-ward-collapsed')
    tap('ui_patient_card_028', description=True, first=True)
    scene('journey-card-expanded', capture.labels('ui_patient_card_024'), contains=True)
    tap('ui_patient_card_027', description=True, first=True)
    scene('journey-card-collapsed')
    tap('ui_ward_navigation_chrome_004', description=True)
    scene('journey-drawer', capture.labels('drawer_settings_administration'))
    back()
    closed()
    scene('journey-drawer-back')
    tap('ward_save_pdf_online')
    scene('journey-report-entry', capture.labels('ui_shift_doctor_picker_001'))
    back()
    scene('journey-report-back')

    def rotated(landscape):
        deadline = time.monotonic() + 15
        while time.monotonic() < deadline:
            _, tree = capture.hierarchy()
            app = next((node for node in tree.iter('node') if node.get('package') == package), None)
            if app is not None:
                bounds = capture.text_bounds(app)
                if (bounds['width'] > bounds['height']) == landscape:
                    return
            time.sleep(.5)
        raise capture.EvidenceError('Demo rotation did not settle')

    # Rotation recreates the activity without resetting the offline session.
    before = {}
    for key in ('accelerometer_rotation', 'user_rotation'):
        value = capture.adb('shell', 'settings', 'get', 'system', key).stdout.decode().strip()
        if value not in ('null', '0', '1', '2', '3'):
            raise capture.EvidenceError('Unexpected owned AVD rotation setting')
        before[key] = value
    try:
        capture.adb('shell', 'settings', 'put', 'system', 'accelerometer_rotation', '0')
        capture.adb('shell', 'settings', 'put', 'system', 'user_rotation', '1')
        rotated(True)
        closed()
        scene('journey-landscape-recreation')
        capture.adb('shell', 'settings', 'put', 'system', 'user_rotation', '0')
        rotated(False)
        closed()
        scene('journey-portrait-recreation')
    finally:
        verified()
        for key, value in before.items():
            capture.adb('shell', 'settings', 'delete' if value == 'null' else 'put', 'system', key,
                        *([] if value == 'null' else [value]))

    for appearance, font in [('ui_app_appearance_002', 'ui_app_font_scale_002'),
                             ('ui_app_appearance_003', 'ui_app_font_scale_004'),
                             ('ui_app_appearance_004', 'ui_app_font_scale_004')]:
        settings()
        tap(appearance, scroll=True)
        tap(font, scroll=True)
        tap('ui_back', description=True)
        scene('journey-' + appearance + '-ward')
        tap('ui_patient_card_028', description=True, first=True)
        scene('journey-' + appearance + '-expanded', capture.labels('ui_patient_card_024'), contains=True)
        tap('ui_patient_card_027', description=True, first=True)
    # No final confirmation or delivery action is part of these journeys.
