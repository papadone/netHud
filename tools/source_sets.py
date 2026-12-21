#!/usr/bin/env python3
"""Select compile-time source/resource sets; no runtime build flag or dependencies.

Shared .java files remain valid Development Java. Balanced comment directives
remove entire integration regions from Release before javac (not an optimizer).
"""
import hashlib
import json
from pathlib import Path
import shutil
import sys
import xml.etree.ElementTree as ET

INTEGRATIONS = {'NetMonitor.java', 'DashboardView.java', 'MainActivity.java'}


def project(text, development, name):
    active = []
    output = []
    for number, line in enumerate(text.splitlines(keepends=True), 1):
        directive = line.strip()
        if directive.startswith('// #'):
            if name not in INTEGRATIONS:
                raise ValueError(f'{name}:{number}: directives outside integration files')
            if directive == '// #if DEVELOPMENT':
                active.append(development)
            elif directive == '// #endif' and active:
                active.pop()
            else:
                raise ValueError(f'{name}:{number}: unknown/unbalanced directive')
            # Keep source line numbers for javac diagnostics in either configuration.
            output.append('\n')
        else:
            output.append(line if all(active) else '\n')
    if active:
        raise ValueError(f'{name}: unterminated DEVELOPMENT region')
    return ''.join(output)


def development_identity(manifest, res):
    namespace = 'http://schemas.android.com/apk/res/android'
    ET.register_namespace('android', namespace)
    android = '{' + namespace + '}'
    tree = ET.fromstring(manifest)
    package = tree.attrib['package']
    tree.set('package', package + '.dev')
    app = tree.find('application')
    app.set(android + 'debuggable', 'true')
    for permission in list(tree.findall('uses-permission')):
        if permission.get(android + 'name') == 'android.permission.REQUEST_INSTALL_PACKAGES':
            tree.remove(permission)
    for component in list(app):
        if component.get(android + 'name') in ('.UpdateJob', '.UpdateResultReceiver'):
            app.remove(component)
    for attribute in ('icon', 'roundIcon'):
        app.set(android + attribute, '@mipmap/ic_launcher_dev')
    for component in app:
        if component.tag in ('activity', 'service', 'receiver', 'provider'):
            name = component.attrib[android + 'name']
            if name.startswith('.'):
                component.set(android + 'name', package + name)

    for locale in ('values', 'values-ru'):
        path = res / locale / 'strings.xml'
        strings = ET.parse(path)
        for key in ('app_name', 'notification_title', 'overlay_settings_error_message'):
            item = strings.find(f"string[@name='{key}']")
            if item is None or 'NetHUD' not in (item.text or ''):
                raise ValueError(f'missing NetHUD text in {locale}/{key}')
            item.text = item.text.replace('NetHUD', 'NetHUD DEV')
        footer = strings.find("string[@name='footer_build']")
        if footer is None or footer.text != 'Release':
            raise ValueError(f'unexpected build label in {locale}/footer_build')
        footer.text = 'Development'
        strings.write(path, encoding='utf-8', xml_declaration=True)
    return ET.tostring(tree, encoding='unicode')


def prepare(root, variant, output):
    if variant not in ('development', 'release'):
        raise ValueError('expected development or release')
    output.mkdir()  # exclusive private work directory
    selected = []
    for source_root in [root / 'src', root / 'variants' / variant / 'src']:
        for path in sorted(source_root.rglob('*.java')):
            relative = path.relative_to(source_root)
            target = output / 'src' / relative
            if target.exists():
                raise ValueError(f'duplicate source: {relative}')
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(project(path.read_text(encoding='utf-8'), variant == 'development', path.name), encoding='utf-8')
            selected.append(str(path.relative_to(root)))
    shutil.copytree(root / 'res', output / 'res')
    resource_root = root / 'variants' / variant / 'res'
    for path in sorted(resource_root.rglob('*')):
        if not path.is_file():
            continue
        target = output / 'res' / path.relative_to(resource_root)
        # Distinct filenames for variant values: shared strings are never overwritten.
        if target.exists():
            raise ValueError(f'duplicate resource: {target.relative_to(output)}')
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(path, target)
    manifest = (root / 'AndroidManifest.xml').read_text(encoding='utf-8')
    assert manifest.count('android:debuggable="false"') == 1
    if variant == 'development':
        manifest = development_identity(manifest, output / 'res')
    (output / 'AndroidManifest.xml').write_text(manifest, encoding='utf-8')
    hashes = {str(p.relative_to(output)): hashlib.sha256(p.read_bytes()).hexdigest()
              for p in sorted(output.rglob('*')) if p.is_file()}
    (output / 'inputs.json').write_text(json.dumps(dict(variant=variant, sources=selected, sha256=hashes), indent=2) + '\n')


if __name__ == '__main__':
    prepare(Path(sys.argv[1]), sys.argv[2], Path(sys.argv[3]))
