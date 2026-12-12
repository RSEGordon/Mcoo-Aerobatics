"""Two fresh integrated clients, communicating only over machine-local loopback."""
import os, subprocess, sys, time, tempfile
from pathlib import Path

runner = Path(__file__).with_name('run.py')
lab = runner.resolve().parents[2]/'.sandbox'
exchange = Path(tempfile.mkdtemp(prefix='loopback-',dir=lab))
env = dict(os.environ, LAB_EXCHANGE=str(exchange))
env.pop('LAB_FA',None)
profile = 'baseline' if sys.argv[1:] == ['--aerobatics-2'] else 'legacy'
host = subprocess.Popen([sys.executable,str(runner),profile+'_host'],env=env,creationflags=subprocess.CREATE_NO_WINDOW)
try:
    for _ in range(100):
        if (exchange/'port.txt').exists():
            break
        if host.poll() is not None:
            raise RuntimeError('Host exited before the game was ready')
        time.sleep(1)
    else:
        raise TimeoutError('Legacy host did not start')
    subprocess.run([sys.executable,str(runner),profile+'_guest'],env=env,check=True)
finally:
    (exchange/'done.txt').touch()
    code = host.wait(timeout=200)
if code:
    raise SystemExit(code)
