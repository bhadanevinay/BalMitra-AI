"""Original BalMitra illustrations. Procedural layered shapes; no external imagery."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter
import json, math
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'android/app/src/main/res/drawable-nodpi'; OUT.mkdir(parents=True,exist_ok=True)
S=3
def canvas(): return Image.new('RGBA',(512*S,512*S))
im=canvas()
def color(c): return tuple(int(c[i:i+2],16) for i in (1,3,5))
def shape(box,top,bottom=None,kind='ellipse',radius=30):
    global im
    b=tuple(int(x*S) for x in box); mask=Image.new('L',im.size); d=ImageDraw.Draw(mask)
    if kind=='ellipse': d.ellipse(b,fill=255)
    else: d.rounded_rectangle(b,radius=radius*S,fill=255)
    a=color(top); z=color(bottom or top); grad=Image.new('RGBA',im.size); pix=ImageDraw.Draw(grad)
    for y in range(b[1],b[3]+1):
        t=(y-b[1])/max(1,b[3]-b[1]); t=min(1,t*.85+max(0,t-.5)*.3)
        pix.line((b[0],y,b[2],y),fill=tuple(round(a[j]*(1-t)+z[j]*t) for j in range(3))+(255,))
    im.alpha_composite(Image.composite(grad,Image.new('RGBA',im.size),mask))
def poly(points,c): ImageDraw.Draw(im).polygon([(int(x*S),int(y*S)) for x,y in points],fill=c)
def line(points,c,w=5): ImageDraw.Draw(im).line([(int(x*S),int(y*S)) for x,y in points],fill=c,width=w*S,joint='curve')
def shadow(box):
    global im
    layer=canvas(); ImageDraw.Draw(layer).ellipse(tuple(int(x*S) for x in box),fill=(70,45,112,45)); im.alpha_composite(layer.filter(ImageFilter.GaussianBlur(10*S)))
def eye(x,y,size=1):
    shape((x-23*size,y-31*size,x+23*size,y+31*size),'#FFFFFF','#E7DAF8'); shape((x-9*size,y-19*size,x+12*size,y+21*size),'#39304C','#211B35'); shape((x-5*size,y-17*size,x+3*size,y-7*size),'#FFFFFF')
def star(x,y,r=22,c='#FFCC67'):
    poly([(x+(r if i%2==0 else r*.47)*math.sin(i*math.pi/5),y-(r if i%2==0 else r*.47)*math.cos(i*math.pi/5)) for i in range(10)],c)
def book(x=130,y=319,w=252,h=120):
    poly([(x-8,y+8),(x+w/2,y+28),(x+w+8,y+8),(x+w,y+h),(x+w/2,y+h+14),(x,y+h)],'#6851B6')
    poly([(x,y),(x+w/2,y+20),(x+w/2,y+h),(x,y+h-20)],'#FFFAE8'); poly([(x+w/2,y+20),(x+w,y),(x+w,y+h-20),(x+w/2,y+h)],'#EEE4C9')
    line([(x+w/2,y+25),(x+w/2,y+h)],'#CBBFD7',3)
    for i in range(3):
        line([(x+18,y+30+i*20),(x+w/2-20,y+45+i*20)],'#C8B8E2',3); line([(x+w/2+18,y+45+i*20),(x+w-18,y+30+i*20)],'#B9A5D4',3)
def owl():
    shadow((108,424,417,463)); poly([(132,173),(119,66),(220,123)],'#9071E8'); poly([(290,123),(391,66),(382,176)],'#9071E8')
    shape((111,106,402,423),'#B49AF8','#6C45C8'); shape((145,232,367,414),'#D7C7FF','#A080E9')
    shape((131,141,260,293),'#F8F0FF','#DAC8FF'); shape((252,141,382,293),'#F8F0FF','#DAC8FF'); eye(202,212,1.12); eye(311,212,1.12)
    shape((135,259,176,278),'#F1A5CB'); shape((337,259,378,278),'#F1A5CB'); poly([(234,267),(280,267),(257,301)],'#FFC66C')
    shape((169,413,239,446),'#FFD884','#EFA852'); shape((279,413,349,446),'#FFD884','#EFA852'); book()
    shape((98,300,155,368),'#A286ED','#7350C9'); shape((360,300,417,368),'#A286ED','#7350C9'); star(438,140,23); star(71,227,17); shape((163,122,205,136),'#CCB8FF')
def fox():
    shadow((125,431,399,460)); poly([(129,200),(125,67),(233,159)],'#E88C50'); poly([(282,159),(391,67),(384,203)],'#E88C50'); poly([(149,161),(145,104),(195,157)],'#FFE6CF'); poly([(321,157),(371,104),(364,161)],'#FFE6CF')
    shape((149,255,365,440),'#FFB578','#DD7749'); shape((109,133,404,350),'#FFCA8A','#EF9252'); shape((131,240,382,354),'#FFF4DD','#FFD9BC'); eye(190,215,.8); eye(324,215,.8); shape((240,263,276,289),'#4B3341','#211B35'); line([(257,287),(257,306),(242,315)],'#764950',4); line([(257,306),(273,315)],'#764950',4); book(153,352,204,80); star(430,170)
def elephant():
    shadow((88,427,424,463)); shape((63,139,203,323),'#BCE1EF','#74B4CD'); shape((311,139,451,323),'#BCE1EF','#74B4CD'); shape((96,167,178,283),'#EED2EA','#D4ABCD'); shape((334,167,416,283),'#EED2EA','#D4ABCD'); shape((151,260,367,445),'#BCE1EF','#6BA9C5'); shape((123,95,391,353),'#D4EBF4','#8DC2D5'); eye(190,222,.75); eye(324,222,.75); shape((219,247,293,422),'#BCE1EF','#72ACC6','round',40); shape((256,362,338,423),'#A3CFDF','#72ACC6','round',27); line([(236,318),(275,321)],'#72A9C4',3); star(415,100)
def astronaut():
    shadow((116,430,399,463)); shape((107,67,408,353),'#F9FCFF','#B9D8EB'); shape((130,94,383,324),'#8B79C7','#5C4B9A'); shape((162,126,354,315),'#FFDEB9','#E9A773'); shape((160,114,357,185),'#594348','#322A38'); poly([(169,150),(163,225),(187,173),(208,199),(230,157),(267,185),(291,157),(333,194),(344,143)],'#42333F'); eye(214,226,.66); eye(305,226,.66); line([(236,275),(257,286),(279,275)],'#A96558',5); shape((153,326,364,446),'#F7FBFF','#BBD4EC','round',42); shape((218,356,300,409),'#A797E3','#7960C9','round',18); star(260,383,17); star(425,132,24)
def planet():
    shadow((93,418,416,456)); shape((132,112,379,365),'#F9BF75','#D57842');
    for y,w in [(160,10),(211,16),(269,14),(315,10)]: line([(145,y),(210,y+22),(300,y+24),(365,y+3)],'#F7D09C',w)
    layer=canvas(); d=ImageDraw.Draw(layer); d.arc((46*S,175*S,458*S,340*S),0,185,fill='#C1A1EA',width=29*S); d.arc((46*S,175*S,458*S,340*S),0,178,fill='#E3D0FF',width=10*S); im.alpha_composite(layer); shape((386,72,454,140),'#A7DBFA','#729FD5'); star(79,128); star(392,400,15)
def flask():
    shadow((111,420,399,459)); shape((211,83,301,278),'#D3EDFF','#B6D8F0','round',12); poly([(212,214),(105,372),(114,416),(153,435),(362,435),(401,416),(408,372),(300,214)],'#B5DCF2'); poly([(178,295),(129,378),(138,406),(373,406),(383,380),(333,295)],'#91D8CD'); shape((204,77,308,114),'#ECF8FF','#A7CBE8','round',12); shape((178,331,216,369),'#FBEDAA','#EFCB6E'); shape((291,361,316,387),'#E6FFC7','#B3DDA3'); shape((235,268,260,293),'#FBEDAA'); shape((245,166,260,181),'#FFFFFF'); star(391,176)
def camera():
    shadow((90,412,421,451)); shape((179,127,328,212),'#BAA2F5','#8565D5','round',24); shape((82,184,432,415),'#AF91F0','#7451CB','round',46); shape((108,202,406,249),'#CAB7FB','#AC91E9','round',18); shape((171,225,345,399),'#E4D7FF','#AD91DD'); shape((191,245,325,379),'#8777B9','#43356B'); shape((210,259,307,356),'#AACFE5','#6877AE'); shape((221,267,253,299),'#F4F7FF'); shape((356,210,392,234),'#FFE49D','#F2C166','round',9); star(427,116,22)
def microphone():
    shadow((127,420,387,457)); shape((189,78,325,302),'#D8B7FA','#9260CF','round',67); shape((201,90,313,177),'#EDD6FF','#C59CEB','round',55)
    for y in (151,178,205): line([(226,y),(286,y)],'#AD85D2',7)
    d=ImageDraw.Draw(im); d.arc((155*S,143*S,359*S,345*S),0,180,fill='#8065C3',width=15*S); line([(257,345),(257,418)],'#8065C3',17); shape((182,407,332,437),'#B198E1','#8368C3','round',15); star(396,139)
def blocks():
    shadow((79,417,432,457)); shape((83,201,238,409),'#A4C3FA','#7192D6','round',29); shape((195,95,349,305),'#FFE29E','#EAB75D','round',29); shape((291,252,441,430),'#F7B2C0','#D67F9F','round',29)
    from PIL import ImageFont
    f=ImageFont.truetype('C:/Windows/Fonts/arialbd.ttf',123*S)
    d=ImageDraw.Draw(im)
    for x,y,t in [(115,235,'1'),(224,126,'2'),(324,272,'3')]: d.text((x*S,(y+5)*S),t,font=f,fill='#816D8A'); d.text((x*S,y*S),t,font=f,fill='#FFFAF3')
def bulb():
    shadow((149,425,363,454)); shape((134,82,382,330),'#FFF1B7','#F8CB67'); shape((203,296,310,370),'#F9D574','#DFAB4C','round',22); shape((201,351,312,402),'#D1C9E3','#A397BE','round',12); shape((222,394,290,422),'#9C8CAB','#796A93','round',12); line([(223,311),(218,225),(256,250),(294,225),(289,311)],'#D5A74F',10); shape((170,119,210,173),'#FFFAE4'); star(419,147)
def water():
    shadow((102,416,410,457)); shape((97,289,415,417),'#BFDDFA','#81B9E3'); shape((137,304,376,382),'#E7F6FF','#B1DBF0'); poly([(257,64),(152,241),(256,327),(361,241)],'#90CFF1'); shape((155,182,359,347),'#B9E9FF','#73BCE6'); shape((187,198,222,238),'#F0FDFF'); eye(220,278,.4); eye(295,278,.4); line([(241,309),(257,318),(275,308)],'#3D7AAB',4); shape((337,72,409,143),'#FFF0B3','#F8CD71'); star(104,135)
def leaf():
    shadow((119,427,398,457)); shape((155,354,360,440),'#F1B28C','#C88269','round',26); line([(257,370),(257,182)],'#75A77E',14); shape((118,167,256,284),'#C5ECB3','#8AC190'); shape((258,109,408,239),'#D4EDB3','#8ABD80'); line([(147,198),(256,276),(371,145)],'#F1F5CD',6); star(92,111,18)
generators={'owl':owl,'fox':fox,'elephant':elephant,'astronaut':astronaut,'planet':planet,'flask':flask,'camera':camera,'microphone':microphone,'blocks':blocks,'bulb':bulb,'water':water,'leaf':leaf,'book':lambda:(shadow((105,408,412,450)),book(71,157,370,245)),'star':lambda:star(256,256,155)}
manifest=[]
for name,fn in generators.items():
    im=canvas(); fn(); im=im.resize((512,512),Image.Resampling.LANCZOS); path=OUT/f'art_{name}.webp'; im.save(path,'WEBP',quality=90,method=6)
    manifest.append({'name':name,'path':str(path.relative_to(ROOT)),'width':512,'height':512,'bytes':path.stat().st_size,'creator':'BalMitra AI procedural artwork','license':'CC0-1.0','source':'tools/generate_assets.py'})
(ROOT/'assets/manifest.json').write_text(json.dumps(manifest,indent=2),encoding='utf-8')
(ROOT/'assets/LICENSE.txt').write_text('Original BalMitra procedural artwork is dedicated to the public domain under CC0 1.0. No stock images, remote image API or third-party characters were used. See https://creativecommons.org/publicdomain/zero/1.0/\n',encoding='utf-8')
print(f'Generated {len(manifest)} original illustrations, {sum(x["bytes"] for x in manifest):,} bytes.')
