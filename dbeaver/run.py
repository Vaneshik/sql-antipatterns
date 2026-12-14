#!/usr/bin/env python3
"""Launch the built plugin on macOS with its own DBeaver workspace and Python."""

import argparse
import os
from pathlib import Path
import xml.etree.ElementTree as ET

from build import configuration, run


def workbench(platform, profile, *options):
    java = platform / 'jre/Contents/Home/bin/java'
    launcher = next((platform / 'plugins').glob('org.eclipse.equinox.launcher_*.jar'))
    home = profile / 'home'
    home.mkdir(exist_ok=True)
    return [java, '-XstartOnFirstThread', f'-Duser.home={home}', *options, '-jar', launcher,
            '-configuration', profile / 'configuration', '-data', profile / 'workspace',
            '-application', 'org.jkiss.dbeaver.ui.app.standalone.standalone',
            '-product', 'org.jkiss.dbeaver.ui.app.standalone.product', '-nosplash', '-consoleLog']


def main():
    here = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='Check the local runtime without opening the GUI')
    parser.add_argument('--dbeaver-home', type=Path, default=Path('/Applications/DBeaver.app/Contents/Eclipse'))
    parser.add_argument('--venv', type=Path, default=here.parent / 'demo/target/analysis-venv')
    args = parser.parse_args()
    platform = args.dbeaver_home.resolve()
    python = args.venv.absolute() / 'bin/python3'
    java = platform / 'jre/Contents/Home/bin/java'
    plugin = ET.parse(here / 'feature.xml').getroot().find('plugin')
    name, version = plugin.get('id'), plugin.get('version')
    bundle = here / f'target/repository/plugins/{name}_{version}.jar'
    for path in (java, python, bundle):
        if not path.is_file():
            raise SystemExit(f'Не найден {path}. Инструкции по сборке есть в README.md.')
    run(python, '-I', '-B', '-c', 'import pglast, sqlglot, z3')
    profile = here / 'target/local'
    config = profile / 'configuration'
    configuration(platform, config, [f'{name},{version},{bundle.as_uri()},4,false'])
    command = workbench(platform, profile)
    if args.check:
        run(java, '-version')
        print(f'{name} {version} · {profile}')
        return
    env = dict(os.environ, PATH=str(python.parent) + os.pathsep + os.environ['PATH'])
    run(*command, env=env)


if __name__ == '__main__':
    main()
