# Prints Rivedi's coral Material 3 schemes (Theme.kt: CoralLight, CoralDark). Run: python3 scripts/scheme.py
import math
def srgb_to_lin(c):
    c/=255; return c/12.92 if c<=0.04045 else ((c+0.055)/1.055)**2.4
def lin_to_srgb(c):
    c = 12.92*c if c<=0.0031308 else 1.055*c**(1/2.4)-0.055
    return c
Xn,Yn,Zn=0.95047,1.0,1.08883
def rgb_to_lch(h):
    r,g,b=[srgb_to_lin(int(h[i:i+2],16)) for i in (0,2,4)]
    X=0.4124*r+0.3576*g+0.1805*b; Y=0.2126*r+0.7152*g+0.0722*b; Z=0.0193*r+0.1192*g+0.9505*b
    f=lambda t: t**(1/3) if t>216/24389 else (24389/27*t+16)/116
    fx,fy,fz=f(X/Xn),f(Y/Yn),f(Z/Zn)
    L=116*fy-16; a=500*(fx-fy); bb=200*(fy-fz)
    return L, math.hypot(a,bb), math.degrees(math.atan2(bb,a))%360
def lch_to_rgb(L,C,H):
    a=C*math.cos(math.radians(H)); b=C*math.sin(math.radians(H))
    fy=(L+16)/116; fx=fy+a/500; fz=fy-b/200
    finv=lambda t: t**3 if t**3>216/24389 else (116*t-16)/(24389/27)
    X,Y,Z=finv(fx)*Xn,finv(fy)*Yn,finv(fz)*Zn
    r=3.2406*X-1.5372*Y-0.4986*Z; g=-0.9689*X+1.8758*Y+0.0415*Z; bl=0.0557*X-0.2040*Y+1.0570*Z
    return [lin_to_srgb(v) for v in (r,g,bl)]
def tone(H,C,T):
    # reduce chroma until in gamut, keeping tone (L*) and hue exact
    c=C
    while True:
        rgb=lch_to_rgb(T,c,H)
        if all(-1e-4<=v<=1+1e-4 for v in rgb) or c<=0: break
        c-=0.25
    rgb=[min(1,max(0,v)) for v in rgb]
    return '%02X%02X%02X'%tuple(round(v*255) for v in rgb)
L,C,H=rgb_to_lch('E2957A')
print('# coral L*=%.1f C=%.1f H=%.1f'%(L,C,H))
P=lambda T: tone(H,min(C,48),T)
S=lambda T: tone(H,16,T)
Tt=lambda T: tone((H+60)%360,24,T)   # tertiary: analogous warm gold
N=lambda T: tone(H,4,T)
NV=lambda T: tone(H,8,T)
E=lambda T: tone(25,60,T)  # error red
roles_light = dict(primary=P(40),onPrimary=P(100),primaryContainer=P(90),onPrimaryContainer=P(10),inversePrimary=P(80),
 secondary=S(40),onSecondary=S(100),secondaryContainer=S(90),onSecondaryContainer=S(10),
 tertiary=Tt(40),onTertiary=Tt(100),tertiaryContainer=Tt(90),onTertiaryContainer=Tt(10),
 background=N(98),onBackground=N(10),surface=N(98),onSurface=N(10),surfaceVariant=NV(90),onSurfaceVariant=NV(30),
 surfaceTint=P(40),inverseSurface=N(20),inverseOnSurface=N(95),error=E(40),onError=E(100),errorContainer=E(90),onErrorContainer=E(10),
 outline=NV(50),outlineVariant=NV(80),scrim=N(0),surfaceBright=N(98),surfaceContainer=N(94),surfaceContainerHigh=N(92),
 surfaceContainerHighest=N(90),surfaceContainerLow=N(96),surfaceContainerLowest=N(100),surfaceDim=N(87))
roles_dark = dict(primary=P(80),onPrimary=P(20),primaryContainer=P(30),onPrimaryContainer=P(90),inversePrimary=P(40),
 secondary=S(80),onSecondary=S(20),secondaryContainer=S(30),onSecondaryContainer=S(90),
 tertiary=Tt(80),onTertiary=Tt(20),tertiaryContainer=Tt(30),onTertiaryContainer=Tt(90),
 background=N(6),onBackground=N(90),surface=N(6),onSurface=N(90),surfaceVariant=NV(30),onSurfaceVariant=NV(80),
 surfaceTint=P(80),inverseSurface=N(90),inverseOnSurface=N(20),error=E(80),onError=E(20),errorContainer=E(30),onErrorContainer=E(90),
 outline=NV(60),outlineVariant=NV(30),scrim=N(0),surfaceBright=N(24),surfaceContainer=N(12),surfaceContainerHigh=N(17),
 surfaceContainerHighest=N(22),surfaceContainerLow=N(10),surfaceContainerLowest=N(4),surfaceDim=N(6))
def kt(name,d,fn):
    print(f'internal val {name}: ColorScheme = {fn}(')
    for k,v in d.items(): print(f'    {k} = Color(0xFF{v}),')
    print(')')
kt('CoralLight',roles_light,'lightColorScheme'); print(); kt('CoralDark',roles_dark,'darkColorScheme')
