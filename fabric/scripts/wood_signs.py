"""Adapt original sign resources to the 26.4 block-model layout."""
import base64
import struct
import zlib
from pathlib import Path
from stone import read, write, loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'
DATA = ROOT / 'generated/resources/data'
TABLES = ROOT / 'main/resources/data/tfc/loot_table/blocks'
METALS = ('copper', 'bronze', 'bismuth_bronze', 'black_bronze', 'wrought_iron', 'steel', 'black_steel', 'blue_steel', 'red_steel')
PLAIN_MAP = zlib.decompress(base64.b64decode('eNrF1clu6zgQBVCSVcXiqNGDRluy5XmTxP//ba8TJS2850UvuhctQODi4Aq4BISrBAgUJLRgYYQVTngRRBSJSEUmclGIcvFK1OLXz6MyyDCjTEmQKElqydJIK530MsgoE5nKTOaykOXilazlks8hx5xypUChIqUVK6OscsqroKJKVKoylatClYtXqlaNeuo5X0CBBRUKABAINDAYsODAQ4AICaSQQQ4FlItXUEMDT57zJZRY0ufHAREJNTIatOjQY8CICaaYYY4FlotXWGODTzPnV7DCFa0UASERaWIyZMmRp0CREkopo5wKKhevqKaGWprza1jjmtZKg0ZNWmvWRlvttNdBR53oVGc614UuF690rRvdfvffwAY3tFEMjEysmdmwZceeA0dOOOWMcy64XLzimhtuv/tvYYtb2ioDBg0ZbdgYY40z3gQTTWJSk5ncFKZcvDK1aUz73b+CCiuqlAWLlqy2bI211llvg402sanNbG4LWy5e2do2trVzvoYaa6qVA4eOnHbsjLPOOe+Ciy5xqctc7gpXLl652jWudXO+gQYbapQHj5689uyNt95574OPPvGpz3zuC18uXvnaN771c76FFltqi1CGVViHTdgGE2xwwYcQYkhCGrKQh9+9CnVoQhvmfAcddtQVsYyruI6buI0m2uiijyHGmMQ0ZjGPv3sV69jENs75Hnrsqf/1Pz+d6tVO7dWbelcf6qkmdVJndVFXdVN39VCv/vb5fuV0xpnIZNZBDzvYwxu8wwGOMMEJznCBK9zgDg/43T/g+Xk+5/vXOecil3mHPe5wjwOOeMAjTnjCM17wije84wNffcBuvn9dcCEKWXTU0472NNBIBzrSRCc604WudKM7PejVB3rO969LLkUpy073eqf3etCjPuijnvRJn/VFX/VN3/VDv/qgf/qveCVWctVxzzve88AjH/jIE5/4zBe+8o3v/OBXH/gJc37Na7GW6870Zmf2ZjCjOZijmczJnM3FXM3N3M3DvPqonzjnN7wRG7npbG93dm8HO9qDPdrJnuzZXuzV3uzdPuyrj3/33/JWbOW2c73bub0b3OgO7ugmd3Jnd3FXd3N393CvPriP7/4VV6KSVed7v/N7P/jRH/zRT/7kz/7ir/7m7/7hX33wP/1rrkUt6y70YRf2YQhjOIRjmMIpnMMlXMMt3MMjvPrXOecbbkQjm5H6uIv7OMQxHuIxTvEUz/ESr/EW7/ERu/in9/Fj7s8bbkUr26/1+t4rlQxylAd5lNMfe6YXf5Pvy37pjjvRye6f9vJ1T9/E+7Kfuude9PJf//+YUvpf/vvPgUq+zr8AtnHVNQ=='))
HANGING_MAP = zlib.decompress(base64.b64decode('eNrtVNtyIykMBSQBTXO/2nG3ndiZyf9/oaed8VQlc/FO1e7jimpK4nDQaaECGTHJFNNsYobNzDLHPAssssQyQ7j+ZFkWWWWTP2LkxCVXXPOJGz5zyx33PPDIE8+88M/spK7Xouo2d3XnCxJSKKHFJIyYhRVOeBFEFElkUcRHdtRJZ33zmu56vHsIBBIUaJjAwAwWHHgIECFBhvJBf5i2/NOPqG/ebvsQCSUq1DihwRktOvQYMGLCjAUrNvy6DW+CieajmmF2Zm+QiCQp0jSRoZksOfIUKFKiTIUqNfpKb/SK16vWn2pxV/Dv7A13JJVSC654xBM+4wue8YKv+GVT/YYMOQoEvO2VWzb9U8YL7umAB1popQUWvJ1zpgu90pd33bcztkHv/K3m4n5vt5x68y9whhd4hhMcYYUFDvAEe9jBgA5ndmF/0i3193pcxFm8iGdxEkexikUcxJPYi50Yooszr+KP/Pu/XPiZv/BnfuJHvvKFH/gT3/MdH7zzs7h84kvFjbjfoTTK6M2v0DalA07syFa2sAN7Ynu2Y4N1doYL/JJTX/9zExYsWrLSKqvtZI2drbXOehvsX/EdOHTkpFNOu8kZNzvrnPMuuH/iMs+98ODRk5deee0nb/zsrXfe++CjT7/FF7/6oz9tTwUPIkDAQEEGFXSYgglzsMEFH0KIIf0WX8IajuG0PTQ8iggRI0UZVdRxiibO0UYXfQwxxvQQZ4knkSBhoiSTSjpNyaQ52eSSTyHFlB7iLPMsMmTMlGVWWecpmzxnm132OeSY00OcFV5EgYKFiiyq6DIVU+Ziiyu+hBJLeoizujV5hYqVqqyq6jpVU+dqq6u+hhpreoizxpto0LBRk0013aZm2txsc8230GJLD3HWeRcdOnbqsquu+9RNn7vtrvseeuzpIc4GH2LAwEFDDjX0mIYZ87DDDT/CiCM9xG89uLrVZVdcdc11N9xu857cwS3b+t/0/2oXm22x1Ta7CdvmukVlW13t9X97aN8APcRMuQ=='))


def png_read(path):
    data = path.read_bytes()
    if data[:8] != b'\x89PNG\r\n\x1a\n': raise ValueError(path)
    pos, compressed, palette, alpha = 8, bytearray(), b'', b''
    while pos < len(data):
        size = struct.unpack_from('>I', data, pos)[0]
        typ, chunk = data[pos+4:pos+8], data[pos+8:pos+8+size]
        pos += 12 + size
        if typ == b'IHDR':
            width, height, depth, color, _, _, interlace = struct.unpack('>IIBBBBB', chunk)
            if depth != 8 or color not in (2, 3, 6) or interlace: raise ValueError(f'Unsupported PNG: {path}')
        elif typ == b'IDAT': compressed.extend(chunk)
        elif typ == b'PLTE': palette = chunk
        elif typ == b'tRNS': alpha = chunk
        elif typ == b'IEND': break
    raw = zlib.decompress(compressed)
    bpp = {2: 3, 3: 1, 6: 4}[color]
    stride, cursor, previous, pixels = width*bpp, 0, bytearray(width*bpp), []
    def paeth(a,b,c):
        p = a+b-c
        pa,pb,pc = abs(p-a),abs(p-b),abs(p-c)
        return a if pa <= pb and pa <= pc else b if pb <= pc else c
    for _ in range(height):
        mode = raw[cursor]; cursor += 1
        line = bytearray(raw[cursor:cursor+stride]); cursor += stride
        for x in range(stride):
            a = line[x-bpp] if x >= bpp else 0
            b = previous[x]
            c = previous[x-bpp] if x >= bpp else 0
            add = (0, a, b, (a+b)//2, paeth(a,b,c))[mode]
            line[x] = (line[x] + add) & 255
        for x in range(0,stride,bpp):
            if color == 6: pixels.append(tuple(line[x:x+4]))
            elif color == 2: pixels.append((*line[x:x+3],255))
            else:
                index = line[x]; pixels.append((*palette[index*3:index*3+3], alpha[index] if index < len(alpha) else 255))
        previous = line
    return width,height,pixels


def png_write(path, width, height, pixels):
    def chunk(typ, data):
        return struct.pack('>I',len(data)) + typ + data + struct.pack('>I',zlib.crc32(typ+data) & 0xffffffff)
    rows = bytearray()
    for y in range(height):
        rows.append(0)
        for pixel in pixels[y*width:(y+1)*width]: rows.extend(pixel)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR',struct.pack('>IIBBBBB',width,height,8,6,0,0,0))
                     + chunk(b'IDAT',zlib.compress(rows,9)) + chunk(b'IEND',b''))


def convert_sprite(source, target, mapping):
    width,height,pixels = png_read(source)
    if (width,height) != (64,32): raise ValueError(f'Unexpected sign texture dimensions: {source}')
    result = []
    for i in range(0,len(mapping),2):
        x,y = mapping[i:i+2]
        result.append((0,0,0,0) if x == 255 else pixels[y*width+x])
    png_write(target,32,32,result)


def palette_sprite(base, key, target_palette, target):
    width,height,pixels = png_read(base)
    _,_,old = png_read(key)
    _,_,new = png_read(target_palette)
    if len(old) != len(new): raise ValueError('Mismatched wood palettes')
    colors = {a[:3]: b[:3] for a,b in zip(old,new)}
    result = [(*colors.get(pixel[:3],pixel[:3]),pixel[3]) for pixel in pixels]
    png_write(target,width,height,result)


def generate(output):
    output = Path(output)
    woods = sorted(p.stem for p in (ASSETS / 'blockstates/wood/sign').glob('*.json'))
    assert len(woods) == 20
    blocks = {f'wood/{kind}/{wood}' for wood in woods for kind in ('sign','wall_sign')}
    blocks.update(f'wood/{kind}/{metal}/{wood}' for wood in woods for metal in METALS for kind in ('hanging_sign','wall_hanging_sign'))
    blocks.update('metal/chain/' + metal for metal in METALS)
    items = {p for p in blocks if '/wall_sign/' not in p and '/wall_hanging_sign/' not in p}
    for metal in METALS:
        # The 1.21 chain parent was renamed in 26.4, and its texture key changed.
        write(output / f'assets/tfc/models/block/metal/chain/{metal}.json', {
            'parent': 'minecraft:block/template_chain',
            'textures': {'texture': f'tfc:block/metal/chain/{metal}', 'particle': f'tfc:block/metal/chain/{metal}'},
        })
    for name in sorted(blocks):
        table = loot_node(read(TABLES / (name + '.json')))
        table['random_sequence'] = 'tfc:blocks/' + name
        write(output / 'data/tfc/loot_table/blocks' / (name + '.json'), table)
    for name in sorted(items):
        if name.startswith('metal/chain/'): continue
        recipe = read(DATA / 'tfc/recipe/crafting' / (name + '.json'))
        recipe['key'] = {k: v['item'] if 'item' in v else '#' + v['tag'] for k,v in recipe['key'].items()}
        write(output / 'data/tfc/recipe/crafting' / (name + '.json'), recipe)
    for namespace,group,name in [('minecraft','block','mineable/axe'), ('minecraft','block','mineable/pickaxe'),
                                  ('minecraft','item','signs'), ('minecraft','item','hanging_signs'),
                                  ('minecraft','block','standing_signs'), ('minecraft','block','ceiling_hanging_signs'),
                                  ('minecraft','block','mineable/hoe'), ('c','block','chains'), ('c','item','chains')]:
        src = DATA / namespace / 'tags' / group / (name + '.json')
        if not src.exists(): continue
        values = [v for v in read(src)['values'] if isinstance(v,str) and v.startswith('tfc:') and v[4:] in (blocks if group == 'block' else items)]
        if not values: continue
        dst = output / 'data' / namespace / 'tags' / group / (name + '.json')
        previous = read(dst) if dst.exists() else {'values':[]}
        previous['values'].extend(v for v in values if v not in previous['values'])
        write(dst,previous)
    # Vanilla groups wall and ceiling sign blocks separately for placement and updates.
    for tag, kind in (('wall_signs', 'wall_sign'), ('wall_hanging_signs', 'wall_hanging_sign')):
        dst = output / f'data/minecraft/tags/block/{tag}.json'
        previous = read(dst) if dst.exists() else {'values': []}
        previous['values'].extend('tfc:' + block for block in sorted(blocks) if block.startswith('wood/' + kind + '/') and 'tfc:' + block not in previous['values'])
        write(dst, previous)
    dst = output / 'data/minecraft/tags/block/chains.json'
    previous = read(dst) if dst.exists() else {'values': []}
    previous['values'].extend('tfc:metal/chain/' + metal for metal in METALS if 'tfc:metal/chain/' + metal not in previous['values'])
    write(dst, previous)
    for wood in woods:
        for name in ('sign_head','hanging_sign_head'):
            palette_sprite(ASSETS / f'textures/item/wood/{name}.png', ASSETS / 'textures/color_palettes/wood/planks/palette.png',
                ASSETS / f'textures/color_palettes/wood/plank_items/{wood}.png', output / f'assets/tfc/textures/item/wood/{name}_{wood}.png')
        convert_sprite(ASSETS / f'textures/entity/signs/{wood}.png', output / f'assets/tfc/textures/block/signs/{wood}.png',PLAIN_MAP)
        for metal in METALS:
            convert_sprite(ASSETS / f'textures/entity/signs/hanging/{metal}/{wood}.png',
                output / f'assets/tfc/textures/block/hanging_signs/{metal}/{wood}.png', HANGING_MAP)
    return blocks,items


def finish(output):
    output = Path(output) / 'assets/tfc'
    woods = sorted(p.stem for p in (ASSETS / 'blockstates/wood/sign').glob('*.json'))
    for wood in woods:
        for hanging in (False, True):
            for metal in METALS if hanging else ('',):
                suffix = f'{metal}/{wood}' if hanging else wood
                texture = f'tfc:block/hanging_signs/{suffix}' if hanging else f'tfc:block/signs/{wood}'
                for attachment in (False,True) if hanging else (False,):
                    mid = 'attached_' if attachment else ''
                    for rot in range(4):
                        template = ('template_' + ('attached_' if attachment else '') + 'hanging_sign' if hanging else 'template_sign') + f'_rot_{rot}'
                        model = f'block/wood/sign_render/{"hanging/" if hanging else "plain/"}{suffix}/{mid}rot_{rot}'
                        write(output / f'models/{model}.json', {'parent':f'minecraft:block/{template}', 'textures': {'all':texture,'particle':f'tfc:block/wood/planks/{wood}'}})
                wallmodel = f'block/wood/sign_render/{"hanging/" if hanging else "plain/"}{suffix}/wall'
                template = 'template_wall_hanging_sign' if hanging else 'template_wall_sign'
                write(output / f'models/{wallmodel}.json', {'parent': f'minecraft:block/{template}', 'textures': {'all':texture,'particle':f'tfc:block/wood/planks/{wood}'}})
                ground = {}
                for attached in (False,True) if hanging else (False,):
                    for rot in range(16):
                        key = f'attached={str(attached).lower()},rotation={rot}' if hanging else f'rotation={rot}'
                        model = f'tfc:block/wood/sign_render/{"hanging/" if hanging else "plain/"}{suffix}/{"attached_" if attached else ""}rot_{rot%4}'
                        entry = {'model':model}
                        if rot//4: entry['y'] = (rot//4)*90
                        ground[key] = entry
                groundpath = f'wood/{"hanging_sign" if hanging else "sign"}/{suffix}'
                write(output / f'blockstates/{groundpath}.json', {'variants':ground})
                wall = {f'facing={direction}': {'model':'tfc:'+wallmodel, **({'y':angle} if angle else {})}
                        for direction,angle in (('south',0),('west',90),('north',180),('east',270))}
                wallpath = f'wood/{"wall_hanging_sign" if hanging else "wall_sign"}/{suffix}'
                write(output / f'blockstates/{wallpath}.json', {'variants':wall})


def editor(output):
    """Draw the sign editor pictures: hanging signs are original art, standing signs are cut from the entity texture."""
    output = Path(output) / 'assets/tfc/textures/gui'
    for source in (ASSETS / 'textures/gui/hanging_signs').rglob('*.png'):
        target = output / 'hanging_signs' / source.relative_to(ASSETS / 'textures/gui/hanging_signs')
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(source.read_bytes())
    for source in (ASSETS / 'textures/entity/signs').glob('*.png'):
        width, height, pixels = png_read(source)
        if (width, height) != (64, 32): raise ValueError(source)
        art = [(0, 0, 0, 0)] * (24 * 26)
        for y in range(12):
            for x in range(24): art[y * 24 + x] = pixels[(2 + y) * 64 + 2 + x]
        for y in range(14):
            for x in range(2): art[(12 + y) * 24 + 11 + x] = pixels[(16 + y) * 64 + 2 + x]
        png_write(output / 'signs' / source.name, 24, 26, art)
