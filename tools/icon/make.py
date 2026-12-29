# The simple icon: 24x24 grid, nothing near the corners (apps round them off). python3 simple.py -> simple.png, preview.png
from PIL import Image, ImageDraw
TEAL=(53,201,180);NAVY=(16,31,50);SCREEN=(28,54,84);W=(254,254,254)
i=Image.new('RGB',(24,24),TEAL);d=ImageDraw.Draw(i)
d.rectangle([6,2,17,21],fill=NAVY)      # phone
d.rectangle([7,4,16,19],fill=SCREEN)    # glass
for k,w in enumerate([1,3,5,6,6,5,3,1]): d.line([9,8+k,9+w-1,8+k],fill=W)  # play
i.resize((480,480),Image.NEAREST).save('simple.png')
s=Image.new('RGB',(560,280),(30,31,36))
for size,px,py in((240,20,20),(96,290,20),(48,410,20),(32,410,90),(24,410,140)):
    m=Image.new('L',(size*4,size*4));ImageDraw.Draw(m).rounded_rectangle([0,0,size*4-1,size*4-1],size*4//5,fill=255)
    s.paste(i.resize((size,size),Image.NEAREST),(px,py),m.resize((size,size)))
s.save('preview.png')
