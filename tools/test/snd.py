import wave,numpy as np,re
w=wave.open('/tmp/rec.wav');sr=w.getframerate();a=np.frombuffer(w.readframes(w.getnframes()),np.int16).astype(float)
t0=int(open('/tmp/rec.start').read());st=[(int(m[1]),m[2][:28]) for m in re.finditer(r'STEP (\d+) (.*)',open('/tmp/t.log').read())]
for t,n in st:
    e=int((t-t0)/1000*sr);s=a[max(0,e-int(.7*sr)):e]
    if len(s)<sr//4: continue
    f=np.abs(np.fft.rfft(s*np.hanning(len(s))));print(f'{n:30} loud={np.sqrt((s**2).mean()):7.0f} tone={np.fft.rfftfreq(len(s),1/sr)[f.argmax()]:6.0f} Hz')
