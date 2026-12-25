# 子プロセスの最大 RSS と壁時計を測る。使い方: python3 peak.py <コマンド> [引数...]（/usr/bin/time が無い環境用）
import resource, subprocess, sys, time
t=time.time(); p=subprocess.run(sys.argv[1:],capture_output=True,text=True); e=time.time()-t
print(f"{e:.3f} s  {resource.getrusage(resource.RUSAGE_CHILDREN).ru_maxrss} KB  rc={p.returncode} {p.stdout.strip()[:16]}")
