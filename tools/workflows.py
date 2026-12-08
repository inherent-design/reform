"""Run the one inspected shared workflow pin; source tasks and provider data stay here."""
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import sys

ROOT=Path(__file__).resolve().parents[1]


def tooling_root():
    config=json.loads((ROOT/'mod-workflows.json').read_text())
    pin=config['tooling']['sha']
    if config['tooling']['repository']!='inherent-design/mc-mod-workflows' or not re.fullmatch(r'[a-f0-9]{40}',pin) or pin=='0'*40:
        raise ValueError('Select the inspected shared tooling repository and full commit')
    selected=os.environ.get('MC_MOD_WORKFLOWS_ROOT')
    if not selected:
        spec=importlib.util.find_spec('mc_mod_workflows')
        if spec and spec.origin:selected=str(Path(spec.origin).resolve().parents[1])
    path=Path(selected).resolve() if selected else ROOT/'.cache/mc-mod-workflows'/pin
    if not path.exists():
        path.mkdir(parents=True,exist_ok=False)
        subprocess.run(['git','init','-q',str(path)],check=True)
        subprocess.run(['git','-C',str(path),'remote','add','origin','https://github.com/inherent-design/mc-mod-workflows.git'],check=True)
        subprocess.run(['git','-C',str(path),'fetch','--depth','1','origin',pin],check=True)
        subprocess.run(['git','-C',str(path),'checkout','--detach',pin],check=True)
    sha=subprocess.check_output(['git','-C',str(path),'rev-parse','HEAD'],text=True).strip()
    dirty=subprocess.check_output(['git','-C',str(path),'status','--porcelain'],text=True).strip()
    if sha!=pin or dirty:raise ValueError('Shared tooling checkout differs from the clean configured commit; inspect it before retrying')
    return path


def shared_module(name):
    sys.path.insert(0,str(tooling_root()))
    import importlib
    return importlib.import_module('mc_mod_workflows.'+name)


def run(argv):
    env=dict(os.environ);env['PYTHONPATH']=str(tooling_root())
    return subprocess.call([sys.executable,'-m','mc_mod_workflows','--root',str(ROOT),*argv],env=env)

if __name__=='__main__':
    try:sys.exit(run(sys.argv[1:]))
    except (OSError,ValueError,subprocess.CalledProcessError):
        print('Shared workflow setup failed; inspect the configured pin and retained checkout before retrying.',file=sys.stderr)
        sys.exit(1)
