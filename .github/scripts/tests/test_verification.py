"""Deterministic evidence/selection checks; no Gradle, ADB, network or live data."""

import importlib.util
import hashlib
import io
import json
import os
from pathlib import Path
import struct
import sys
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET
import zlib

SCRIPTS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(SCRIPTS))
import emulator_inventory as inventory


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, SCRIPTS / file)
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


capture = load('capture_test', 'capture-emulator.py')
runner = load('runner_test', 'run-emulator.py')
mutations = load('mutation_test', 'check-test-mutations.py')


def png(dark=False, visible=True, channels=4, filter_kind=0):
    width, height = 40, 20
    rows = []
    for y in range(height):
        row = bytearray()
        for x in range(width):
            foreground = visible and 8 <= x < 20 and 4 <= y < 15
            value = (235 if foreground else 5) if dark else (25 if foreground else 240)
            row.extend([value] * 3 + ([255] if channels == 4 else []))
        rows.append(row)
    raw = bytearray()
    for y, row in enumerate(rows):
        previous = rows[y - 1] if y else bytes(len(row))
        raw.append(filter_kind)
        for i, value in enumerate(row):
            a = row[i - channels] if i >= channels else 0
            b = previous[i]
            c = previous[i - channels] if i >= channels else 0
            predictors = [0, a, b, (a + b) // 2]
            estimate = a + b - c
            nearest = min((a, b, c), key=lambda candidate: abs(estimate - candidate))
            predictor = predictors[filter_kind] if filter_kind < 4 else nearest
            raw.append((value - predictor) % 256)
    def chunk(kind, data):
        return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))
    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8,
            6 if channels == 4 else 2, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(raw)) + chunk(b'IEND', b''))


BOUNDS = dict(left=0, right=40, top=0, bottom=20)


class PixelEvidenceTest(unittest.TestCase):
    def test_visible_text_in_both_themes_all_filters_and_formats(self):
        for dark in (False, True):
            for channels in (3, 4):
                for filter_kind in range(5):
                    result = capture.text_pixel_evidence(png(dark, True, channels, filter_kind), BOUNDS)
                    self.assertEqual(132, result['contrastPixels'])

    def test_uniform_light_and_dark_do_not_count_as_text(self):
        for dark in (False, True):
            with self.assertRaises(capture.EvidenceError):
                capture.text_pixel_evidence(png(dark, False), BOUNDS)

    def test_invalid_bounds_and_missing_pixel_header_fail(self):
        with self.assertRaises(capture.EvidenceError):
            capture.text_pixel_evidence(png(), dict(BOUNDS, right=41))
        with self.assertRaises(capture.EvidenceError):
            capture.text_pixel_evidence(b'\x89PNG\r\n\x1a\n', BOUNDS)

    def test_delayed_pixels_keep_first_blank_and_do_not_restart(self):
        frames = iter([png(visible=False), png()])
        clock = [0]
        tree = b'<hierarchy><node resource-id="ward_render_ready"/></hierarchy>'
        def screenshot(output, name):
            data = next(frames)
            (output / (name + '.png')).write_bytes(data)
            return data
        with tempfile.TemporaryDirectory() as directory, \
                patch.object(capture, 'hierarchy', return_value=(tree, ET.fromstring(tree))), \
                patch.object(capture, 'screenshot', side_effect=screenshot), \
                patch.object(capture.time, 'monotonic', side_effect=lambda: clock[0]), \
                patch.object(capture.time, 'sleep', side_effect=lambda seconds: clock.__setitem__(0, clock[0] + seconds)), \
                patch.object(capture, 'adb', side_effect=AssertionError('No restart/action permitted')):
            report = dict(fontScaleEvidence={})
            capture.wait_for_text_pixels(Path(directory), 'demo', BOUNDS, report)
            self.assertEqual([False, True], [row['visible'] for row in report['fontScaleEvidence']['demoVisibility']])
            self.assertEqual(png(visible=False), (Path(directory) / 'demo-before-visible.png').read_bytes())

    def test_persistent_blank_hits_deadline(self):
        clock = [0]
        raw = b'<hierarchy><node resource-id="ward_waiting_offset"/></hierarchy>'
        with tempfile.TemporaryDirectory() as directory, \
                patch.object(capture, 'hierarchy', return_value=(raw, ET.fromstring(raw))), \
                patch.object(capture, 'screenshot', return_value=png(visible=False)), \
                patch.object(capture.time, 'monotonic', side_effect=lambda: clock[0]), \
                patch.object(capture.time, 'sleep', side_effect=lambda seconds: clock.__setitem__(0, clock[0] + seconds)):
            with self.assertRaisesRegex(capture.EvidenceError, '45 seconds'):
                capture.wait_for_text_pixels(Path(directory), 'demo', BOUNDS, dict(fontScaleEvidence={}))


class ProvenanceTest(unittest.TestCase):
    def test_receipt_requires_matching_source_mode_and_bytes(self):
        for kind, mode in [('debug', 'enabled'), ('demo', 'enabled'), ('demo', 'disabled')]:
            with self.subTest(kind=kind, mode=mode), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                directory = root / ('ci-output/' + kind + '-apk')
                directory.mkdir(parents=True)
                version = root / 'android/gradle/app-version.properties'
                version.parent.mkdir(parents=True)
                version.write_text('versionCode=7\nversionName=1.0.6\n')
                apk = directory / 'app.apk'
                apk.write_bytes(b'owned dummy APK bytes')
                digest = hashlib.sha256(apk.read_bytes()).hexdigest()
                receipt = dict(operation=kind + '-apk', sourceCommit='owned-source', run='1', attempt='1',
                    apk=apk.name, sha256=digest, versionProperties=version.read_text().strip(),
                    demoMinified=mode == 'enabled' if kind == 'demo' else None)
                (directory / 'SHA256SUMS.txt').write_text(digest + '  app.apk\n')
                info = directory / 'build-info.json'
                info.write_text(json.dumps(receipt))
                environment = dict(GITHUB_ACTIONS='true', RUNNER_ENVIRONMENT='github-hosted',
                    GITHUB_SHA='owned-source', GITHUB_RUN_ID='1', GITHUB_RUN_ATTEMPT='1', CI_DEMO_MINIFICATION=mode)
                with patch.object(capture, 'ROOT', root), patch.dict(os.environ, environment):
                    self.assertEqual(apk, capture.verified_build_apk(kind))
                    for field, value in [('sourceCommit', 'wrong-source'), ('sha256', 'wrong-hash'),
                                         ('demoMinified', not receipt['demoMinified'])]:
                        info.write_text(json.dumps(dict(receipt, **{field: value})))
                        with self.assertRaises(capture.EvidenceError):
                            capture.verified_build_apk(kind)
                    info.write_text(json.dumps(receipt))
                    with patch.dict(os.environ, CI_DEMO_MINIFICATION='unknown'):
                        with self.assertRaises(capture.EvidenceError):
                            capture.verified_build_apk(kind)


class InventoryTest(unittest.TestCase):
    def test_all_methods_are_explicitly_accounted_for(self):
        self.assertEqual(9, inventory.check_sources()['excluded'])

    def test_extended_batches_are_stable_disjoint_and_bounded(self):
        groups = inventory.batches('extended')
        flat = [case for group in groups for case in group]
        self.assertEqual(sorted(inventory.inventory('extended')), flat)
        self.assertEqual(len(flat), len(set(flat)))
        self.assertTrue(all(0 < len(group) <= 50 for group in groups))

    def test_core_order_and_single_batch_are_preserved(self):
        self.assertEqual([inventory.inventory('core')], inventory.batches('core'))

    def test_duplicate_unknown_and_opt_in_selectors_fail(self):
        case = '#'.join(inventory.inventory('core')[0])
        for requested in (case + ',' + case, 'unknown#case',
                          'com.hos.rushdpatients.ui.login.PhysicalBiometricTest#physical'):
            with self.assertRaises(ValueError):
                inventory.selected_cases('extended', requested)

    def test_api_all_excludes_pending_37_but_preserves_both(self):
        self.assertEqual([23, 29, 34, 35, 36], inventory.api_selection('all'))
        self.assertEqual([23, 35], inventory.api_selection('both'))
        self.assertEqual([37], inventory.api_selection('37'))
        with self.assertRaises(ValueError):
            inventory.api_selection('preview')

    def test_unavailable_image_is_failure_not_skip(self):
        with patch.object(inventory.urllib.request, 'urlopen') as request:
            request.return_value.__enter__.return_value.read.return_value = b'<repository/>'
            with self.assertRaisesRegex(ValueError, 'UNAVAILABLE'):
                inventory.require_images([37])


class OutcomeTest(unittest.TestCase):
    def test_drawer_diagnostics_accept_only_fixed_phases_and_scalar_fields(self):
        state = b'drawer_state phase=initialize_before offset=NaN width=960.0 closed=-960.0 open=0.0 current=0 target=0 anchors=2'
        animated = b'drawer_state phase=open_after offset=-1.2E-4 width=960.0 closed=-960.0 open=0.0 current=1 target=1 anchors=2'
        bounds = b'drawer_geometry drawerLeft=68.0 drawerRight=1080.0 scrimLeft=0.0 scrimRight=1080.0'
        probe = b'drawer_probe nanBits=2143289344 finiteBits=-998227968 expectedBits=-998227968'
        raw = b'\n'.join([b'private text', state, animated, bounds, probe, state + b' private text',
                          state.replace(b'initialize_before', b'private-phase'),
                          bounds.replace(b'68.0', b'private-value'), probe + b' private text',
                          probe.replace(b'2143289344', b'private-value')])
        self.assertEqual(b'\n'.join([state, animated, bounds, probe]) + b'\n', capture.drawer_diagnostics(raw))

    def test_only_real_test_failures_kill_mutants(self):
        base = dict(tests=4, failures=0, errors=0, skipped=0)
        self.assertEqual('passed', mutations.classify(base, 0, False))
        self.assertEqual('survived', mutations.classify(base, 0, True))
        self.assertEqual('killed', mutations.classify(dict(base, failures=1), 1, True))
        self.assertEqual('invalid', mutations.classify(dict(base, tests=0), 1, True))
        self.assertEqual('invalid', mutations.classify(base, 1, True))
        self.assertEqual('invalid', mutations.classify(dict(base, skipped=1), 0, True))

    def test_each_mutation_has_exactly_one_target(self):
        for name, relative, old, new, _ in mutations.MUTATIONS:
            self.assertNotEqual(old, new)
            self.assertEqual(1, (mutations.ROOT / (mutations.PREFIX + relative)).read_text().count(old), name)

    def test_runner_retains_frames_without_arbitrary_assertion_content(self):
        case = ('com.hos.rushdpatients.pdf.PdfTextWrappingTest', 'example')
        data = (f'INSTRUMENTATION_STATUS: stack=java.lang.AssertionError: not-public-detail\n'
                f'\tat {case[0]}.example(PdfTextWrappingTest.kt:10)\n'
                f'INSTRUMENTATION_STATUS: class={case[0]}\nINSTRUMENTATION_STATUS: test={case[1]}\n'
                'INSTRUMENTATION_STATUS_CODE: -2\nINSTRUMENTATION_CODE: -1\n').encode()
        output = io.StringIO()
        cases, finished = runner.record_instrumentation(data, b'', {case}, output)
        self.assertEqual({case: -2}, cases)
        self.assertTrue(finished)
        self.assertIn('PdfTextWrappingTest.kt:10', output.getvalue())
        self.assertNotIn('not-public-detail', output.getvalue())


if __name__ == '__main__':
    unittest.main()
