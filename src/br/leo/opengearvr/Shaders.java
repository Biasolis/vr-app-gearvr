package br.leo.opengearvr;

/**
 * Um programa por ambiente. Todos traçam um raio por pixel, já com a distorção da lente.
 * Mundo: X direita, Y frente, Z para cima, em metros, cabeça na origem.
 */
final class Shaders {
    static final int HOME = 0, CINEMA = 1, LOUNGE = 2, OPEN_AIR = 3, PHOTO = 4, VIDEO360 = 5, SPLASH = 6, WORLD = 7, SOLAR = 8, TARGET = 9, QUIZ = 10, ISLAND = 11, BROWSER = 12, AR = 13, MONITOR = 14, COUNT = 15;

    static final String VERTEX =
            "attribute vec2 p; varying vec2 uv; void main(){ uv=p; gl_Position=vec4(p,0.,1.); }";

    private static final String HEADER =
            "precision highp float;\n"
            + "varying vec2 uv;\n"
            + "uniform vec3 R,U,F; uniform float aspect,zoom,vol,hold,time;\n"
            + "uniform int ask; uniform sampler2D dlg;\n"
            + "const float CENTER=0.475; const float IPD=0.064;\n"
            + "float hash(vec3 p){ return fract(sin(dot(p,vec3(12.9898,78.233,37.719)))*43758.5453); }\n"
            // Painel vertical de frente para o usuário: devolve uv (0..1) ou -1.
            + "vec2 panel(vec3 ro, vec3 rd, vec3 c, vec2 size){\n"
            + "  if(rd.y<=0.0) return vec2(-1.0); float t=(c.y-ro.y)/rd.y; vec3 q=ro+rd*t-c;\n"
            + "  vec2 k=vec2(q.x/size.x+0.5, 0.5-q.z/size.y);\n"
            + "  if(k.x<0.0||k.x>1.0||k.y<0.0||k.y>1.0) return vec2(-1.0); return k; }\n"
            + "vec3 stars(vec3 rd){ return vec3(step(0.993,hash(floor(rd*140.0)))*step(0.0,rd.z)); }\n";

    private static final String SCREEN =
            "#extension GL_OES_EGL_image_external : require\n";

    private static final String VIDEO =
            "uniform samplerExternalOES movie; uniform mat4 movieMatrix; uniform float movieAspect;\n"
            + "vec3 movieAt(vec2 k){ return texture2D(movie, (movieMatrix*vec4(k.x,1.0-k.y,0.0,1.0)).xy).rgb; }\n"
            // Tela plana: mantém a proporção do vídeo com faixas pretas; sem vídeo, mostra um fundo.
            + "vec3 screenColor(vec2 k){\n"
            + "  if(movieAspect<=0.0) return vec3(0.12,0.16,0.3)+0.1*sin(vec3(k.x*3.0+time,k.y*4.0,time*0.5));\n"
            + "  float a=movieAspect/(16.0/9.0); vec2 s=a>1.0?vec2(1.0,1.0/a):vec2(a,1.0);\n"
            + "  vec2 m=(k-0.5)/s+0.5;\n"
            + "  if(m.x<0.0||m.x>1.0||m.y<0.0||m.y>1.0) return vec3(0.0); return movieAt(m); }\n";

    private static final String MAIN =
            "void main(){\n"
            + "  float eye=uv.x<0.0?-1.0:1.0;\n"
            + "  vec2 p=vec2((uv.x-eye*CENTER)*aspect, uv.y);\n"
            + "  float r2=dot(p,p); if(r2>1.0){ gl_FragColor=vec4(0,0,0,1); return; }\n"
            + "  vec2 h=p*(1.0+0.22*r2+0.24*r2*r2)*1.05;\n"
            + "  vec2 d=h/zoom;\n"
            + "  vec3 rd=normalize(F+R*d.x+U*d.y);\n"
            + "  vec3 col=scene(R*(eye*IPD*0.5), rd);\n"
            + "  if(vol>=0.0 && abs(h.x)<0.3 && h.y<-0.3 && h.y>-0.36)\n"
            + "    col=(h.x+0.3)/0.6<vol ? vec3(0.2,1.0,0.5) : vec3(0.25);\n"
            + "  if(hold>0.0 && abs(h.x)<0.3 && h.y<-0.4 && h.y>-0.44)\n"
            + "    col=(h.x+0.3)/0.6<hold ? vec3(1.0,0.6,0.2) : vec3(0.25);\n"
            + "  if(ask>0 && abs(h.x)<0.5 && abs(h.y)<0.25){\n"
            + "    vec4 t=texture2D(dlg, vec2(h.x+0.5, (0.5-h.y*2.0)*0.5+(ask==2?0.5:0.0))); col=mix(col,t.rgb,t.a); }\n"
            + "  float m=length(h);\n"
            + "  col=mix(col, vec3(0.0), 0.7*(1.0-smoothstep(0.014,0.018,m)));\n"
            + "  col=mix(col, vec3(1.0), 1.0-smoothstep(0.008,0.011,m));\n"
            + "  gl_FragColor=vec4(col,1.0); }\n";

    // Ambiente do launcher: deque, tapete, lago com pedras, vigas e árvore florida em triângulos.
    private static final String HOME_SCENE =
            "uniform sampler2D menu; uniform float tilt;\n"
            + "vec3 blossom(vec3 rd, vec3 col, float scale, float seed){\n"
            + "  float a=atan(rd.x,rd.y), e=rd.z/length(rd.xy);\n"
            + "  vec2 g=vec2(a*scale + e*scale*0.5, e*scale*0.866);\n"
            + "  vec2 c=floor(g), f=fract(g); float half_=step(1.0,f.x+f.y);\n"
            + "  float n=hash(vec3(c,seed+half_*7.0));\n"
            + "  float cluster=sin(a*3.1+seed)*sin(e*7.0+a*1.7)+0.4*sin(a*9.0);\n"
            + "  float amount=smoothstep(0.12,0.5,e)*(0.45+0.35*cluster);\n"
            + "  if(n<amount) col=mix(vec3(0.62,0.27,0.3), vec3(0.98,0.72,0.66), fract(n*17.0));\n"
            + "  return col; }\n"
            + "vec3 world(vec3 ro, vec3 rd){\n"
            + "  float a=atan(rd.x,rd.y), e=rd.z/length(rd.xy);\n"
            + "  vec3 col=mix(vec3(0.78,0.8,0.82), vec3(0.5,0.6,0.74), clamp(rd.z*1.6,0.0,1.0));\n"
            + "  float ridge=0.07+0.05*sin(a*5.0)+0.025*sin(a*13.0+1.0);\n"
            + "  if(e<ridge) col=vec3(0.33,0.36,0.4);\n"
            // troncos e galhos
            + "  float x=a+0.12*sin(e*6.0);\n"
            + "  if(abs(x+0.75)<0.022*(1.0-e) || abs(x-0.95)<0.016*(1.0-e)) col=vec3(0.14,0.09,0.09);\n"
            + "  if(abs(e-0.3-0.35*(a+0.75))<0.006 && abs(a+0.55)<0.3) col=vec3(0.14,0.09,0.09);\n"
            + "  col=blossom(rd,col,16.0,1.0); col=blossom(rd,col,27.0,4.0);\n"
            + "  if(rd.z<0.0){\n"
            + "    float t=(-1.6-ro.z)/rd.z; vec3 q=ro+rd*t;\n"
            + "    float plank=hash(vec3(floor(q.x*4.0),floor(q.y*0.6+floor(q.x*4.0)*0.37),3.0));\n"
            + "    col=vec3(0.3,0.19,0.11)*(0.75+0.35*plank)*(1.0-0.3*step(0.95,fract(q.x*4.0)));\n"
            + "    if(q.y>3.4 && q.y<8.0){\n"
            + "      col=mix(vec3(0.04,0.09,0.11), vec3(0.35,0.42,0.48), clamp((q.y-3.4)/6.0,0.0,1.0));\n"
            + "      col+=0.03*sin(q.y*19.0+sin(q.x*3.0+time*0.6));\n"
            + "      for(int i=0;i<5;i++){ float k=float(i);\n"
            + "        vec2 s=vec2(-1.1+k*0.55+0.25*sin(k*4.0), 3.9+k*0.65);\n"
            + "        float d=length((q.xy-s)*vec2(1.0,1.5));\n"
            + "        if(d<0.38) col=vec3(0.3,0.27,0.24)*(1.15-d*1.2); } }\n"
            + "    if(abs(q.x)<1.9 && q.y<2.6 && q.y>-2.0){\n"
            + "      float w=step(0.5,fract((q.x+q.y)*2.0))*step(0.5,fract((q.x-q.y)*2.0));\n"
            + "      col=mix(vec3(0.3,0.08,0.05), vec3(0.42,0.17,0.08), w);\n"
            + "      if(abs(q.x)>1.72||q.y>2.42) col=vec3(0.2,0.06,0.04); }\n"
            + "    if(q.y>8.0) col=vec3(0.16,0.12,0.1);\n"
            + "    col*=1.0-0.35*smoothstep(3.0,12.0,length(q.xy)); }\n"
            // viga, pilares e teto
            + "  if(rd.y>0.0){ float t=(8.0-ro.y)/rd.y; vec3 q=ro+rd*t;\n"
            + "    if(q.z>2.5&&q.z<3.1) col=vec3(0.09,0.07,0.07);\n"
            + "    if(abs(abs(q.x)-4.2)<0.16 && q.z<3.0 && q.z>-1.6) col=vec3(0.12,0.08,0.07); }\n"
            + "  if(rd.z>0.0){ float t=(3.0-ro.z)/rd.z; vec3 q=ro+rd*t;\n"
            + "    if(q.y<2.2 && q.y>-6.0) col=vec3(0.11,0.08,0.06)*(1.0+0.6*step(0.85,fract(q.x*1.2))); }\n"
            + "  return col; }\n"
            + "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  vec3 col=world(ro,rd);\n"
            + "  float cs=cos(tilt), sn=sin(tilt);\n"
            // só o painel inclina; o ambiente continua nivelado
            + "  vec3 pr=vec3(rd.x, rd.y*cs+rd.z*sn, rd.z*cs-rd.y*sn);\n"
            + "  vec3 po=vec3(ro.x, ro.y*cs+ro.z*sn, ro.z*cs-ro.y*sn);\n"
            + "  vec2 k=panel(po,pr,vec3(0.0," + Menu.DIST + "," + Menu.PANEL_Z + "),vec2("
            + Menu.PANEL_W + "," + Menu.PANEL_H + "));\n"
            + "  if(k.x>=0.0){ vec4 c=texture2D(menu,k); col=mix(col,c.rgb,c.a); }\n"
            + "  return col; }\n";

    // Sala de cinema em degraus, com o usuário no meio: teto, paredes, fileiras à frente e atrás.
    // Tela de 16 x 9 m a 9,5 m.
    private static final String CINEMA_SCENE =
            "vec3 scene(vec3 ro, vec3 rd){\n"
            // caixa da sala: acha a primeira parede, teto ou fundo
            + "  vec3 hi=vec3(9.5,9.6,7.4), lo=vec3(-9.5,-9.0,-8.0);\n"
            + "  vec3 tt=(mix(lo,hi,step(0.0,rd))-ro)/rd;\n"
            + "  float t=min(min(tt.x,tt.y),tt.z); vec3 q=ro+rd*t; vec3 col;\n"
            + "  if(t==tt.z){\n"                                            // teto
            + "    col=vec3(0.075,0.06,0.07);\n"
            + "    if(fract(q.y/2.4)<0.12) col=vec3(0.035,0.028,0.032);\n"
            + "    vec2 l=fract(q.xy/vec2(3.0,2.4))-0.5;\n"
            + "    float d=length(l*vec2(3.0,2.4));\n"
            + "    col+=vec3(0.9,0.7,0.45)*(1.0-smoothstep(0.07,0.1,d))+vec3(0.08,0.05,0.03)*exp(-d*3.0);\n"
            + "  } else if(t==tt.x){\n"                                     // paredes laterais
            + "    col=vec3(0.12,0.03,0.035)*(0.6+0.4*abs(sin(q.y*5.0)));\n"
            + "    float lz=-0.33*q.y+0.9;\n"
            + "    vec2 l=vec2(fract(q.y/3.3)-0.5,(q.z-lz)/3.3);\n"
            + "    col+=vec3(0.9,0.55,0.25)*exp(-length(l*vec2(14.0,7.0))*1.6);\n"
            + "  } else if(rd.y>0.0){\n"                                    // parede da tela
            + "    col=vec3(0.035,0.012,0.016)*(0.7+0.5*abs(sin(q.x*5.0)));\n"
            + "  } else {\n"                                               // fundo com a janela do projetor
            + "    col=vec3(0.07,0.025,0.03);\n"
            + "    if(abs(q.x)<0.5 && abs(q.z-4.6)<0.3) col=vec3(0.9,0.95,1.0); }\n"
            // piso inclinado
            + "  float den=rd.z+0.3*rd.y;\n"
            + "  if(den<0.0){ float f=(-1.35-0.3*ro.y-ro.z)/den; vec3 g=ro+rd*f;\n"
            + "    if(f>0.0 && f<t){ t=f; float row=fract(g.y/1.15);\n"
            + "      col=vec3(0.06,0.03,0.035)*(row<0.07?1.9:1.0);\n"
            + "      if(abs(abs(g.x)-4.55)<0.45){ col=vec3(0.05,0.045,0.055);\n"
            + "        if(abs(abs(g.x)-4.15)<0.035 && row<0.3) col=vec3(0.25,0.55,1.0); } } }\n"
            // encostos: fileiras de -5 a 7 (negativas ficam atrás)
            + "  for(int i=-5;i<8;i++){\n"
            + "    float y=float(i)*1.15+0.55; float f=(y-ro.y)/rd.y;\n"
            + "    if(f<=0.0 || f>=t) continue;\n"
            + "    vec3 g=ro+rd*f; float top=-0.3-float(i)*0.345; float cell=fract(g.x/0.72)-0.5;\n"
            + "    float ax=abs(g.x); if(ax>8.4 || abs(ax-4.55)<0.6) continue;\n"
            + "    float lim=top-pow(abs(cell)*2.0,4.0)*0.14;\n"
            + "    if(g.z<lim && g.z>top-0.85 && abs(cell)<0.44){ t=f;\n"
            + "      col=vec3(0.2,0.028,0.045)*(0.85+0.3*smoothstep(top-0.3,top,g.z))*(i<0?0.75:1.0-float(i)*0.04); } }\n"
            + "  vec2 k=panel(ro,rd,vec3(0.0,9.5,1.7),vec2(16.0,9.0));\n"
            + "  if(k.x>=0.0 && t>=(9.5-ro.y)/rd.y-0.2) col=screenColor(k);\n"
            + "  return col; }\n";

    // Home theater: tela de 300 polegadas (6,64 x 3,74 m) a 5,5 m.
    private static final String LOUNGE_SCENE =
            "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  vec3 col=vec3(0.09,0.08,0.11);\n"
            + "  if(rd.z<0.0){ float t=(-1.3-ro.z)/rd.z; vec3 q=ro+rd*t;\n"
            + "    col=vec3(0.13,0.075,0.04)*(0.8+0.2*hash(vec3(floor(q.x*5.0),floor(q.y*0.8),1.0)));\n"
            + "    if(abs(q.x)<2.0 && q.y>0.8 && q.y<3.0) col=vec3(0.08,0.09,0.16); }\n"
            + "  if(rd.z>0.0){ float t=(3.2-ro.z)/rd.z; vec3 q=ro+rd*t; col=vec3(0.05,0.05,0.07);\n"
            + "    if(abs(abs(q.x)-3.0)<0.06 && q.y<5.5 && q.y>-3.0) col=vec3(0.4,0.3,0.9); }\n"
            + "  vec2 f=panel(ro,rd,vec3(0.0,4.42,0.4),vec2(6.84,3.94));\n"
            + "  if(f.x>=0.0) col=vec3(0.01);\n"
            + "  vec2 k=panel(ro,rd,vec3(0.0,4.4,0.4),vec2(6.64,3.74));\n"
            + "  if(k.x>=0.0) col=screenColor(k);\n"
            + "  return col; }\n";

    // Cinema ao ar livre: céu estrelado, gramado e tela grande.
    private static final String OPEN_AIR_SCENE =
            "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  vec3 col=mix(vec3(0.09,0.1,0.2), vec3(0.01,0.01,0.04), clamp(rd.z*2.0,0.0,1.0))+stars(rd);\n"
            + "  float m=dot(rd,normalize(vec3(-0.8,0.6,0.55)));\n"
            + "  col=mix(col, vec3(0.95,0.95,0.85), smoothstep(0.9990,0.9994,m));\n"
            + "  float a=atan(rd.x,rd.y);\n"
            + "  if(rd.z<0.06+0.03*sin(a*7.0)+0.02*sin(a*17.0)) col=vec3(0.012,0.025,0.02);\n"
            + "  if(rd.z<0.0){ float t=(-1.5-ro.z)/rd.z; vec2 g=(ro+rd*t).xy;\n"
            + "    col=vec3(0.02,0.06,0.025)*(0.7+0.5*hash(vec3(floor(g*6.0),2.0)))*exp(-t*0.02); }\n"
            + "  if(abs(rd.y)>0.0){ vec2 l=panel(ro,rd,vec3(-6.4,10.0,-1.0),vec2(0.3,2.4));\n"
            + "    vec2 r=panel(ro,rd,vec3(6.4,10.0,-1.0),vec2(0.3,2.4));\n"
            + "    if(l.x>=0.0||r.x>=0.0) col=vec3(0.05); }\n"
            + "  vec2 k=panel(ro,rd,vec3(0.0,10.0,2.8),vec2(14.0,7.9));\n"
            + "  if(k.x>=0.0) col=screenColor(k);\n"
            + "  return col; }\n";

    private static final String SPHERE_UV =
            "  float lon=atan(rd.x,rd.y); float lat=asin(clamp(rd.z,-1.0,1.0));\n"
            + "  vec2 k=vec2(lon/6.2831853+0.5, 0.5-lat/3.1415926);\n";

    private static final String PHOTO_SCENE =
            "uniform sampler2D photo;\n"
            + "vec3 scene(vec3 ro, vec3 rd){\n" + SPHERE_UV
            + "  return texture2D(photo,k).rgb; }\n";

    private static final String VIDEO360_SCENE =
            "vec3 scene(vec3 ro, vec3 rd){\n" + SPHERE_UV
            + "  return movieAt(k); }\n";

    // Abertura: estrelas passando, anéis de luz e o logo surgindo. "time" = segundos desde o início.
    private static final String SPLASH_SCENE =
            "uniform sampler2D menu;\n"
            + "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  float fade=smoothstep(0.0,0.8,time)*(1.0-smoothstep(3.4,4.0,time));\n"
            + "  vec3 col=vec3(0.005,0.005,0.02);\n"
            + "  if(rd.y>0.0){ vec2 c=rd.xz/rd.y; float r=length(c), a=atan(c.y,c.x);\n"
            + "    float star=hash(vec3(floor(a*60.0), floor(log(r+0.05)*14.0-time*7.0), 1.0));\n"
            + "    col+=vec3(0.6,0.75,1.0)*step(0.97,star)*smoothstep(0.2,0.9,r);\n"
            + "    float ring=exp(-pow((r-time*0.55)*9.0,2.0))+exp(-pow((r-time*0.55+0.7)*12.0,2.0));\n"
            + "    col+=mix(vec3(0.5,0.15,0.75),vec3(0.05,0.7,0.75),0.5+0.5*sin(a*2.0+time))*ring*0.7;\n"
            + "    col+=vec3(0.25,0.1,0.45)*exp(-r*2.5)*fade; }\n"
            + "  float grow=1.0+0.6*pow(1.0-clamp(time/1.2,0.0,1.0),3.0);\n"
            + "  vec2 k=panel(ro,rd,vec3(0.0,2.4,0.0),vec2(1.8,1.35)*(2.0-grow));\n"
            + "  if(k.x>=0.0){ vec4 t=texture2D(menu,k); col=mix(col,t.rgb,t.a*fade); }\n"
            + "  return col; }\n";

    // Mundos em malha 3D: cada olho já vem desenhado numa textura; aqui entra a lente.
    private static final String WORLD_SCENE =
            "uniform sampler2D eyeL, eyeR;\n"
            + "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  float z=dot(rd,F);\n"
            + "  vec2 k=vec2(dot(rd,R),dot(rd,U))/z/(2.0*" + Coaster.TAN + ")+0.5;\n"
            + "  return uv.x<0.0 ? texture2D(eyeL,k).rgb : texture2D(eyeR,k).rgb; }\n";

    // Sistema solar: esferas traçadas por raio, órbitas, anéis de Saturno e rótulo.
    private static final String SOLAR_SCENE =
            "uniform vec4 body[9]; uniform float orbit[8]; uniform vec3 cam; uniform vec4 label;\n"
            + "uniform sampler2D menu;\n"
            + "float noise(vec3 p){ vec3 i=floor(p), f=fract(p); f=f*f*(3.0-2.0*f);\n"
            + "  float a=mix(mix(hash(i),hash(i+vec3(1,0,0)),f.x), mix(hash(i+vec3(0,1,0)),hash(i+vec3(1,1,0)),f.x), f.y);\n"
            + "  float b=mix(mix(hash(i+vec3(0,0,1)),hash(i+vec3(1,0,1)),f.x), mix(hash(i+vec3(0,1,1)),hash(i+vec3(1,1,1)),f.x), f.y);\n"
            + "  return mix(a,b,f.z); }\n"
            + "vec3 surface(int i, vec3 n){\n"
            + "  float a=noise(n*4.0), b=noise(n*11.0);\n"
            + "  if(i==0){ float g=noise(n*7.0+time*0.15)*0.6+noise(n*19.0-time*0.2)*0.4;\n"
            + "    return mix(vec3(1.0,0.45,0.05), vec3(1.0,0.95,0.5), g); }\n"
            + "  if(i==1) return vec3(0.55,0.52,0.5)*(0.6+0.7*b);\n"
            + "  if(i==2) return mix(vec3(0.85,0.65,0.35), vec3(0.98,0.88,0.65), noise(n*vec3(3.0,3.0,9.0)));\n"
            + "  if(i==3){ vec3 c=mix(vec3(0.04,0.18,0.55), vec3(0.15,0.45,0.18), step(0.55,a*0.7+b*0.3));\n"
            + "    c=mix(c, vec3(0.95), step(0.86,abs(n.z))); return mix(c, vec3(1.0), smoothstep(0.55,0.85,noise(n*6.0+9.0))*0.8); }\n"
            + "  if(i==4) return mix(vec3(0.75,0.3,0.12), vec3(0.45,0.2,0.12), b)*(n.z>0.9?1.8:1.0);\n"
            + "  if(i==5){ float s=sin(n.z*16.0+a*2.5);\n"
            + "    vec3 c=mix(vec3(0.72,0.52,0.36), vec3(0.93,0.85,0.7), s*0.5+0.5);\n"
            + "    if(length(n-normalize(vec3(-0.3,-0.9,-0.3)))<0.22) c=vec3(0.75,0.3,0.18); return c; }\n"
            + "  if(i==6) return mix(vec3(0.8,0.68,0.45), vec3(0.95,0.87,0.65), sin(n.z*20.0)*0.5+0.5);\n"
            + "  if(i==7) return vec3(0.55,0.85,0.88)*(0.92+0.1*sin(n.z*9.0));\n"
            + "  return vec3(0.18,0.34,0.85)*(0.85+0.25*noise(n*vec3(3.0,3.0,10.0))); }\n"
            + "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  vec3 o=ro+cam, sun=body[0].xyz;\n"
            + "  vec3 col=vec3(0.004,0.005,0.014)+vec3(step(0.995,hash(floor(rd*170.0))))*0.85;\n"
            + "  float band=dot(rd,normalize(vec3(0.3,0.25,1.0)));\n"
            + "  col+=vec3(0.035,0.03,0.06)*exp(-band*band*18.0);\n"
            + "  float best=1e5;\n"
            + "  if(abs(rd.z)>1e-3){ float t=(sun.z-o.z)/rd.z;\n"
            + "    if(t>0.0){ vec3 q=o+rd*t; float d=length(q.xy-sun.xy); float w=0.0018*t+0.002;\n"
            + "      for(int i=0;i<8;i++) col+=vec3(0.18,0.25,0.4)*(1.0-smoothstep(0.0,w,abs(d-orbit[i]))); } }\n"
            + "  for(int i=0;i<9;i++){\n"
            + "    vec3 oc=o-body[i].xyz; float r=body[i].w; float b=dot(oc,rd); float h=b*b-dot(oc,oc)+r*r;\n"
            + "    if(h>0.0){ float t=-b-sqrt(h); if(t>0.0 && t<best){ best=t;\n"
            + "      vec3 n=(oc+rd*t)/r; col=surface(i,n);\n"
            + "      if(i>0){ vec3 l=normalize(sun-(o+rd*t)); col*=0.38+0.8*max(dot(n,l),0.0); } } } }\n"
            // brilho do Sol
            + "  vec3 os=sun-o; float along=max(dot(os,rd),0.0); float miss=length(os-rd*along);\n"
            + "  if(best>along) col+=vec3(1.0,0.55,0.15)*exp(-max(miss-body[0].w,0.0)*7.0)*0.55*step(body[0].w,miss);\n"
            // anéis de Saturno
            + "  vec3 nr=normalize(vec3(0.0,-0.35,0.94)); float den=dot(rd,nr);\n"
            + "  if(abs(den)>1e-3){ float t=dot(body[6].xyz-o,nr)/den;\n"
            + "    if(t>0.0 && t<best){ float d=length(o+rd*t-body[6].xyz)/body[6].w;\n"
            + "      if(d>1.35 && d<2.3 && abs(d-1.95)>0.04){ float a=0.75*(0.6+0.4*sin(d*40.0));\n"
            + "        col=mix(col, vec3(0.85,0.76,0.58), a); } } }\n"
            + "  if(label.w>0.0){ vec2 k=panel(o,rd,label.xyz,vec2(label.w, label.w*0.375));\n"
            + "    if(k.x>=0.0){ vec4 c=texture2D(menu,k); col=mix(col,c.rgb,c.a); } }\n"
            + "  return col; }\n";

    // Campo de tiro: alvos redondos virados para o jogador, clarão no acerto e placar.
    private static final String TARGET_SCENE =
            "uniform vec4 target[6]; uniform vec4 burst; uniform vec4 label;\n"
            + "uniform sampler2D menu;\n"
            + "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  vec3 col=mix(vec3(0.95,0.7,0.5), vec3(0.22,0.4,0.75), clamp(rd.z*2.2,0.0,1.0));\n"
            + "  float a=atan(rd.x,rd.y);\n"
            + "  if(rd.z<0.07+0.035*sin(a*4.0)+0.02*sin(a*11.0)) col=vec3(0.3,0.24,0.34);\n"
            + "  if(rd.z<0.0){ float t=(-1.6-ro.z)/rd.z; vec2 g=(ro+rd*t).xy;\n"
            + "    vec2 c=floor(g*0.5); col=vec3(0.33,0.45,0.2)*(mod(c.x+c.y,2.0)<0.5?1.0:0.85);\n"
            + "    if(abs(g.y-3.0)<0.08) col=vec3(0.9);\n"
            + "    col=mix(col, vec3(0.6,0.5,0.45), clamp(t/60.0,0.0,1.0)); }\n"
            + "  float best=1e5;\n"
            + "  for(int i=0;i<6;i++){\n"
            + "    float r=target[i].w; if(r<=0.0) continue;\n"
            + "    vec3 c=target[i].xyz, n=normalize(c); float den=dot(rd,n); if(den<0.01) continue;\n"
            + "    float t=dot(c-ro,n)/den; if(t<=0.0 || t>=best) continue;\n"
            + "    float d=length(ro+rd*t-c)/r;\n"
            + "    if(d<1.0){ best=t; col=mod(floor(d*4.0),2.0)<0.5 ? vec3(0.85,0.08,0.1) : vec3(0.97);\n"
            + "      if(d<0.25) col=vec3(1.0,0.8,0.1); if(d>0.94) col=vec3(0.1); }\n"
            // haste até o chão
            + "    }\n"
            + "  if(burst.w<0.45 && burst.y>0.0){\n"
            + "    vec3 n=normalize(burst.xyz); float t=dot(burst.xyz-ro,n)/dot(rd,n);\n"
            + "    if(t>0.0){ vec3 q=ro+rd*t-burst.xyz; float d=length(q); float a2=atan(q.z,q.x);\n"
            + "      float ring=exp(-pow((d-burst.w*2.4)*9.0,2.0))*(0.5+0.5*step(0.0,sin(a2*14.0)));\n"
            + "      col=mix(col, vec3(1.0,0.9,0.3), ring*(1.0-burst.w/0.45)); } }\n"
            + "  if(label.w>0.0){ vec2 k=panel(ro,rd,label.xyz,vec2(label.w, label.w*0.375));\n"
            + "    if(k.x>=0.0){ vec4 c=texture2D(menu,k); col=mix(col,c.rgb,c.a); } }\n"
            + "  return col; }\n";

    // Palco do jogo de perguntas: fundo roxo, holofotes, piso de luzes e o painel.
    private static final String QUIZ_SCENE =
            "uniform sampler2D menu;\n"
            + "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  float a=atan(rd.x,rd.y);\n"
            + "  vec3 col=mix(vec3(0.09,0.03,0.18), vec3(0.015,0.01,0.05), clamp(rd.z*1.5,0.0,1.0));\n"
            + "  for(int i=0;i<4;i++){ float k=float(i);\n"
            + "    float c=-1.2+k*0.8+0.25*sin(time*0.6+k*2.0);\n"
            + "    float w=0.03+0.12*clamp(0.9-rd.z,0.0,1.0);\n"
            + "    col+=mix(vec3(0.5,0.2,0.9),vec3(0.1,0.6,0.9),mod(k,2.0))*exp(-pow((a-c)/w,2.0))*0.18*step(0.0,rd.z); }\n"
            + "  if(rd.z<0.0){ float t=(-1.6-ro.z)/rd.z; vec2 g=(ro+rd*t).xy; float d=length(g);\n"
            + "    float ring=step(0.9,fract(d*0.8-time*0.3));\n"
            + "    col=mix(vec3(0.05,0.02,0.09), vec3(0.45,0.2,0.7), ring*exp(-d*0.18)); }\n"
            + "  vec2 k=panel(ro,rd,vec3(0.0," + Menu.DIST + "," + Menu.PANEL_Z + "),vec2("
            + Menu.PANEL_W + "," + Menu.PANEL_H + "));\n"
            + "  if(k.x>=0.0){ vec4 c=texture2D(menu,k); col=mix(col,c.rgb,c.a); }\n"
            + "  return col; }\n";

    // Ilha vista de cima: mar, grama, e esferas (boneco, pedras, moedas, inimigos) com sombra.
    private static final String ISLAND_SCENE =
            "uniform vec4 ball[20]; uniform float kind[20]; uniform vec2 heading; uniform vec4 label;\n"
            + "uniform sampler2D menu;\n"
            + "const float GROUND=" + Island.GROUND + ";\n"
            + "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  vec3 col=mix(vec3(0.75,0.88,0.98), vec3(0.25,0.55,0.9), clamp(rd.z*2.0,0.0,1.0));\n"
            + "  float best=1e5;\n"
            + "  if(rd.z<0.0){ float t=(GROUND-ro.z)/rd.z; vec3 q=ro+rd*t; best=t;\n"
            + "    float d=length(q.xy-vec2(0.0,4.6));\n"
            + "    if(d<3.2){ float n=hash(vec3(floor(q.xy*9.0),1.0));\n"
            + "      col=vec3(0.28,0.62,0.22)*(0.9+0.18*n); if(d>2.9) col=vec3(0.9,0.8,0.52)*(0.93+0.12*n);\n"
            + "      for(int i=0;i<20;i++){ float r=ball[i].w; if(r>0.0 && (i<1 || i>3)){\n"
            + "        float s=length(q.xy-ball[i].xy)/(r*1.15); if(s<1.0) col*=0.55+0.45*s*s; } } }\n"
            + "    else { float w=sin(q.x*3.0+time*1.3)*sin(q.y*2.3-time);\n"
            + "      col=mix(vec3(0.05,0.35,0.62), vec3(0.12,0.5,0.74), w*0.5+0.5);\n"
            + "      if(d<3.45+0.06*w) col=vec3(0.85,0.95,0.98);\n"
            + "      col=mix(col, vec3(0.6,0.75,0.92), clamp(t/50.0,0.0,1.0)); } }\n"
            + "  vec3 sun=normalize(vec3(-0.4,-0.5,0.75));\n"
            + "  for(int i=0;i<20;i++){\n"
            + "    float r=ball[i].w; if(r<=0.0) continue;\n"
            + "    vec3 oc=ro-ball[i].xyz; float b=dot(oc,rd); float h=b*b-dot(oc,oc)+r*r; if(h<=0.0) continue;\n"
            + "    float t=-b-sqrt(h); if(t<=0.0 || t>=best) continue; best=t;\n"
            + "    vec3 n=(oc+rd*t)/r; float k=kind[i]; vec3 c=vec3(0.5);\n"
            + "    if(k<1.5) c=vec3(0.2,0.35,0.95);\n"
            + "    else if(k<2.5){ c=vec3(0.98,0.76,0.56);\n"
            + "      vec3 f=vec3(heading,0.0), s=vec3(heading.y,-heading.x,0.0);\n"
            + "      vec3 e1=normalize(f+s*0.4+vec3(0,0,0.15)), e2=normalize(f-s*0.4+vec3(0,0,0.15));\n"
            + "      if(dot(n,e1)>0.965||dot(n,e2)>0.965) c=vec3(0.05);\n"
            + "      if(n.z>0.55 && dot(n,f)<0.7) c=vec3(0.8,0.1,0.12); }\n"
            + "    else if(k<3.5) c=vec3(0.25,0.14,0.08);\n"
            + "    else if(k<4.5) c=vec3(0.52,0.5,0.48)*(0.85+0.3*hash(floor(n*5.0)));\n"
            + "    else if(k<5.5) c=vec3(1.0,0.8,0.1)+pow(max(dot(n,sun),0.0),8.0)*0.6;\n"
            + "    else { c=vec3(0.88,0.12,0.16);\n"
            + "      vec3 v=normalize(-ball[i].xyz), s=normalize(cross(v,vec3(0,0,1)));\n"
            + "      vec3 e1=normalize(v+s*0.35+vec3(0,0,0.3)), e2=normalize(v-s*0.35+vec3(0,0,0.3));\n"
            + "      if(dot(n,e1)>0.95||dot(n,e2)>0.95) c=vec3(1.0);\n"
            + "      if(dot(n,e1)>0.99||dot(n,e2)>0.99) c=vec3(0.0); }\n"
            + "    col=c*(0.45+0.65*max(dot(n,sun),0.0)); }\n"
            + "  if(label.w>0.0){ vec2 k=panel(ro,rd,label.xyz,vec2(label.w, label.w*0.375));\n"
            + "    if(k.x>=0.0){ vec4 c=texture2D(menu,k); col=mix(col,c.rgb,c.a); } }\n"
            + "  return col; }\n";

    // Navegador: sala escura, a página numa tela grande, painel de botões ou teclado.
    private static final String BROWSER_SCENE =
            "uniform sampler2D menu; uniform vec4 bar; uniform float barHeight; uniform vec2 pointer;\n"
            + "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  vec3 col=mix(vec3(0.03,0.035,0.06), vec3(0.07,0.09,0.16), clamp(rd.z+0.3,0.0,1.0));\n"
            + "  if(rd.z<0.0){ float t=(-1.6-ro.z)/rd.z; vec2 g=(ro+rd*t).xy;\n"
            + "    float l=max(step(0.98,fract(g.x)),step(0.98,fract(g.y)));\n"
            + "    col=mix(col, vec3(0.14,0.2,0.34), l*exp(-t*0.12)); }\n"
            + "  float sy=" + Browser.SCREEN_Y + "; vec3 sc=vec3(0.0,sy," + Browser.SCREEN_Z + ");\n"
            + "  vec2 sz=vec2(" + Browser.SCREEN_W + "," + Browser.SCREEN_H + ");\n"
            + "  if(panel(ro,rd,sc+vec3(0.0,0.01,0.0),sz+0.08).x>=0.0) col=vec3(0.01);\n"
            + "  vec2 k=panel(ro,rd,sc,sz);\n"
            + "  if(k.x>=0.0){ col=movieAt(k);\n"
            + "    if(pointer.x>=0.0){ float d=length((k-pointer)*sz);\n"
            + "      col=mix(col, vec3(0.1,0.9,0.5), 1.0-smoothstep(0.004,0.007,abs(d-0.03))); } }\n"
            + "  vec2 b=panel(ro,rd,bar.xyz,vec2(bar.w,barHeight));\n"
            + "  if(b.x>=0.0){ vec4 c=texture2D(menu,b); col=mix(col,c.rgb,c.a); }\n"
            + "  return col; }\n";

    // Realidade aumentada: câmera traseira presa à cabeça e, se pedido, o menu no ambiente.
    private static final String AR_SCENE =
            "uniform sampler2D menu; uniform vec2 lens; uniform float flip, menuOn, tilt;\n"
            + "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  vec3 v=vec3(dot(rd,R),dot(rd,U),dot(rd,F));\n"
            + "  vec2 k=v.xy/v.z/lens*0.5+0.5;\n"
            + "  vec3 col=vec3(0.0);\n"
            + "  if(k.x>=0.0&&k.x<=1.0&&k.y>=0.0&&k.y<=1.0){\n"
            // a imagem chega em pé para o aparelho na vertical; aqui ele está deitado
            + "    vec2 q=flip>0.5 ? vec2(1.0-k.y,k.x) : vec2(k.y,1.0-k.x);\n"
            + "    col=texture2D(movie,(movieMatrix*vec4(q,0.0,1.0)).xy).rgb; }\n"
            + "  if(menuOn>0.5){ float cs=cos(tilt), sn=sin(tilt);\n"
            + "    vec3 pr=vec3(rd.x, rd.y*cs+rd.z*sn, rd.z*cs-rd.y*sn);\n"
            + "    vec2 m=panel(vec3(0.0),pr,vec3(0.0," + Menu.DIST + "," + Menu.PANEL_Z + "),vec2("
            + Menu.PANEL_W + "," + Menu.PANEL_H + "));\n"
            + "    if(m.x>=0.0){ vec4 c=texture2D(menu,m); col=mix(col,c.rgb,c.a); } }\n"
            + "  return col; }\n";

    // Monitor do PC: tela 16:9 grande num ambiente escuro, com o aviso de situação.
    private static final String MONITOR_SCENE =
            "uniform sampler2D menu; uniform float live, notice;\n"
            + "vec3 scene(vec3 ro, vec3 rd){\n"
            + "  vec3 col=mix(vec3(0.015,0.018,0.03), vec3(0.05,0.065,0.11), clamp(rd.z+0.3,0.0,1.0));\n"
            + "  if(panel(ro,rd,vec3(0.0,2.61,0.15),vec2(4.48,2.555)).x>=0.0) col=vec3(0.008);\n"
            + "  vec2 k=panel(ro,rd,vec3(0.0,2.6,0.15),vec2(4.4,2.475));\n"
            + "  if(k.x>=0.0 && live>0.5) col=movieAt(k);\n"
            + "  if(notice>0.5){ vec2 n=panel(ro,rd,vec3(0.0,2.3,0.15),vec2(2.2,0.825));\n"
            + "    if(n.x>=0.0){ vec4 c=texture2D(menu,n); col=mix(col,c.rgb,c.a); } }\n"
            + "  return col; }\n";

    static String fragment(int mode) {
        switch (mode) {
            case CINEMA:
                return SCREEN + HEADER + VIDEO + CINEMA_SCENE + MAIN;
            case LOUNGE:
                return SCREEN + HEADER + VIDEO + LOUNGE_SCENE + MAIN;
            case OPEN_AIR:
                return SCREEN + HEADER + VIDEO + OPEN_AIR_SCENE + MAIN;
            case PHOTO:
                return HEADER + PHOTO_SCENE + MAIN;
            case WORLD:
                return HEADER + WORLD_SCENE + MAIN;
            case SOLAR:
                return HEADER + SOLAR_SCENE + MAIN;
            case TARGET:
                return HEADER + TARGET_SCENE + MAIN;
            case QUIZ:
                return HEADER + QUIZ_SCENE + MAIN;
            case ISLAND:
                return HEADER + ISLAND_SCENE + MAIN;
            case BROWSER:
                return SCREEN + HEADER + VIDEO + BROWSER_SCENE + MAIN;
            case AR:
                return SCREEN + HEADER + VIDEO + AR_SCENE + MAIN;
            case MONITOR:
                return SCREEN + HEADER + VIDEO + MONITOR_SCENE + MAIN;
            case SPLASH:
                return HEADER + SPLASH_SCENE + MAIN.replace("col=mix(col, vec3(0.0), 0.7", "col=mix(col, vec3(0.0), 0.0")
                        .replace("1.0-smoothstep(0.008,0.011,m)", "0.0");
            case VIDEO360:
                return SCREEN + HEADER + VIDEO + VIDEO360_SCENE + MAIN;
            default:
                return HEADER + HOME_SCENE + MAIN;
        }
    }

    private Shaders() {
    }
}
