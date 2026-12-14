"""Instantiate OFL variable fonts into stable static weights for Android API 24+."""
from pathlib import Path
import shutil
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
ROOT=Path(__file__).resolve().parents[1]
resources=ROOT/'android/app/src/main/res/font'
sources=ROOT/'assets/fonts';sources.mkdir(parents=True,exist_ok=True)
for family,normal in [('nunito',500),('noto_devanagari',400)]:
    original=sources/f'{family}_variable.ttf'
    if not original.exists(): shutil.copyfile(resources/f'{family}.ttf',original)
    for suffix,weight in [('',normal),('_bold',700),('_extra',800)]:
        font=TTFont(original)
        axes={axis.axisTag:axis.defaultValue for axis in font['fvar'].axes};axes['wght']=weight
        instantiateVariableFont(font,axes,inplace=True).save(resources/f'{family}{suffix}.ttf')
print('Generated six static OFL font faces.')
