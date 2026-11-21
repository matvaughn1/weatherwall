#version 300 es
precision highp float;
precision highp int;

struct buf
{
    mat4 qt_Matrix;
    float qt_Opacity;
    vec2 resolution;
    vec3 sunDir;
    vec3 sunCol;
    vec3 zenCol;
    vec3 horCol;
    vec3 pal1;
    vec3 pal2;
    vec3 pal3;
    float time;
    float lightsOn;
    float snow;
    float wetness;
    float rain;
    float windAmt;
    float fog;
    float flash;
    float coverage;
    float holiday;
};

uniform buf ubuf;

in vec2 qt_TexCoord0;
layout(location = 0) out vec4 fragColor;
float PX;

float horizonY()
{
    return 0.6800491809844970703125;
}

vec3 ambient()
{
    vec3 a = (ubuf.zenCol * 0.60000002384185791015625) + vec3(0.01200000010430812835693359375, 0.01400000043213367462158203125, 0.02199999988079071044921875);
    a = mix(a, vec3(dot(a, vec3(0.333000004291534423828125))), vec3(ubuf.coverage * 0.699999988079071044921875));
    return a + ((vec3(0.800000011920928955078125, 0.85000002384185791015625, 1.0) * ubuf.flash) * 0.60000002384185791015625);
}

vec2 lampPos(float k)
{
    return vec2(((k + 0.5) * 0.62000000476837158203125) + 0.07999999821186065673828125, 0.811999976634979248046875);
}

vec3 lampLight(vec2 q)
{
    float k = floor((q.x - 0.07999999821186065673828125) / 0.62000000476837158203125);
    vec3 l = vec3(0.0);
    for (int j = 0; j <= 1; j++)
    {
        float param = k + float(j);
        vec2 lp = lampPos(param) - vec2(0.0, 0.092000000178813934326171875);
        float d = length((q - lp) * vec2(1.0, 1.2999999523162841796875));
        l += (((vec3(1.0, 0.62000000476837158203125, 0.300000011920928955078125) * ubuf.lightsOn) * 0.550000011920928955078125) * exp((-d) / 0.070000000298023223876953125));
    }
    return l;
}

float sunAmt()
{
    return max(ubuf.sunDir.y, 0.0) * (1.0 - (ubuf.coverage * 0.800000011920928955078125));
}

float hash(inout vec2 p)
{
    p = fract(p * vec2(443.897003173828125, 441.423004150390625));
    p += vec2(dot(p, p.yx + vec2(19.1900005340576171875)));
    return fract((p.x + p.y) * p.x);
}

float _noise(vec2 p)
{
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = (f * f) * (vec2(3.0) - (f * 2.0));
    vec2 param = i;
    float _135 = hash(param);
    vec2 param_1 = i + vec2(1.0, 0.0);
    float _142 = hash(param_1);
    vec2 param_2 = i + vec2(0.0, 1.0);
    float _150 = hash(param_2);
    vec2 param_3 = i + vec2(1.0);
    float _155 = hash(param_3);
    return mix(mix(_135, _142, u.x), mix(_150, _155, u.x), u.y);
}

float box(vec2 p, vec2 lo, vec2 hi)
{
    vec2 a = smoothstep(lo - vec2(PX), lo + vec2(PX), p) * smoothstep(hi + vec2(PX), hi - vec2(PX), p);
    return a.x * a.y;
}

vec4 trees(vec2 q, vec3 L)
{
    float i = floor(q.x / 0.070000000298023223876953125);
    vec2 param = vec2(i, 1.7000000476837158203125);
    float _403 = hash(param);
    float h1 = _403;
    vec2 param_1 = vec2(i, 8.30000019073486328125);
    float _409 = hash(param_1);
    float h2 = _409;
    if (h1 < 0.119999997317790985107421875)
    {
        return vec4(0.0);
    }
    float base = 0.782000005245208740234375 - (h2 * 0.01200000010430812835693359375);
    float hgt = 0.10999999940395355224609375 + (0.10999999940395355224609375 * h1);
    float top = base - hgt;
    bool _436 = q.y < (top - 0.00999999977648258209228515625);
    bool _446;
    if (!_436)
    {
        _446 = q.y > (base + 0.00200000009499490261077880859375);
    }
    else
    {
        _446 = _436;
    }
    if (_446)
    {
        return vec4(0.0);
    }
    float t = clamp((q.y - top) / hgt, 0.0, 1.0);
    float cx = ((i + 0.5) * 0.070000000298023223876953125) + ((h2 - 0.5) * 0.0199999995529651641845703125);
    float sway = ((sin((ubuf.time * (0.699999988079071044921875 + (h1 * 0.60000002384185791015625))) + (i * 2.2999999523162841796875)) * ubuf.windAmt) * 0.004999999888241291046142578125) * (1.0 - t);
    float lx = abs((q.x - cx) - sway);
    float tier = fract(t * 3.400000095367431640625);
    vec2 param_2 = vec2(q.y * 400.0, i);
    float w = ((0.008000000379979610443115234375 + (0.034000001847743988037109375 * t)) * (0.5 + (0.5 * tier))) * (1.0 + (0.1500000059604644775390625 * (_noise(param_2) - 0.5)));
    float inside = (smoothstep(w + PX, w - PX, lx) * step(top, q.y)) * step(q.y, base - 0.008000000379979610443115234375);
    vec2 param_3 = q;
    vec2 param_4 = vec2(cx - 0.0024999999441206455230712890625, base - 0.01200000010430812835693359375);
    vec2 param_5 = vec2(cx + 0.0024999999441206455230712890625, base);
    float trunk = box(param_3, param_4, param_5);
    float a = max(inside, trunk);
    if (a < 0.001000000047497451305389404296875)
    {
        return vec4(0.0);
    }
    vec2 param_6 = q * vec2(350.0, 150.0);
    vec3 c = vec3(0.0350000001490116119384765625, 0.07500000298023223876953125, 0.0500000007450580596923828125) * (0.75 + (0.5 * _noise(param_6)));
    vec2 param_7 = q * vec2(500.0, 260.0);
    float rest = smoothstep(0.449999988079071044921875, 0.0, tier) * (0.5 + (0.5 * _noise(param_7)));
    float sn = clamp(((ubuf.snow * 2.2000000476837158203125) * rest) + (ubuf.snow * 0.300000011920928955078125), 0.0, 1.0) * step(0.0199999995529651641845703125, ubuf.snow);
    c = mix(c, vec3(0.89999997615814208984375, 0.930000007152557373046875, 0.9700000286102294921875), vec3(sn));
    c = mix(c, vec3(0.100000001490116119384765625, 0.070000000298023223876953125, 0.04500000178813934326171875), vec3(trunk * (1.0 - inside)));
    c *= L;
    return vec4(c * a, a);
}

vec3 palette(float k)
{
    float m = mod(k, 3.0);
    vec3 _243;
    if (m < 1.0)
    {
        _243 = ubuf.pal1;
    }
    else
    {
        vec3 _257;
        if (m < 2.0)
        {
            _257 = ubuf.pal2;
        }
        else
        {
            _257 = ubuf.pal3;
        }
        _243 = _257;
    }
    return _243;
}

vec4 townTree(vec2 q, vec3 L, float aspect)
{
    float cx = (aspect * 0.5) + 0.1500000059604644775390625;
    float base = 0.8059999942779541015625;
    float hgt = 0.23999999463558197021484375;
    float top = base - hgt;
    bool _665 = q.y < (top - 0.0199999995529651641845703125);
    bool _673;
    if (!_665)
    {
        _673 = q.y > base;
    }
    else
    {
        _673 = _665;
    }
    bool _684;
    if (!_673)
    {
        _684 = abs(q.x - cx) > 0.0900000035762786865234375;
    }
    else
    {
        _684 = _673;
    }
    if (_684)
    {
        return vec4(0.0);
    }
    float t = clamp((q.y - top) / hgt, 0.0, 1.0);
    float tier = fract(t * 4.0);
    float w = (0.006000000052154064178466796875 + (0.07500000298023223876953125 * t)) * (0.550000011920928955078125 + (0.449999988079071044921875 * tier));
    float inside = smoothstep(w + PX, w - PX, abs(q.x - cx)) * step(top, q.y);
    vec3 c = vec3(0.02999999932944774627685546875, 0.07999999821186065673828125, 0.0500000007450580596923828125) * L;
    c = mix(c, vec3(0.89999997615814208984375, 0.930000007152557373046875, 0.9700000286102294921875) * L, vec3(clamp((ubuf.snow * 2.0) * smoothstep(0.4000000059604644775390625, 0.0, tier), 0.0, 1.0)));
    vec2 g = q * vec2(260.0);
    vec2 cell = floor(g);
    vec2 param = cell + vec2(3.0);
    float _758 = hash(param);
    float h = _758;
    float bulb = (step(0.550000011920928955078125, h) * smoothstep(0.319999992847442626953125, 0.119999997317790985107421875, length(fract(g) - vec2(0.5)))) * inside;
    float tw = 0.64999997615814208984375 + (0.3499999940395355224609375 * sin((ubuf.time * (0.800000011920928955078125 + (h * 1.5))) + (h * 40.0)));
    float param_1 = floor(h * 30.0);
    c += (((palette(param_1) * bulb) * tw) * (0.60000002384185791015625 + (ubuf.lightsOn * 1.39999997615814208984375)));
    float star = smoothstep(0.0089999996125698089599609375, 0.0030000000260770320892333984375, length(q - vec2(cx, top - 0.0040000001899898052215576171875)));
    c += ((vec3(1.0, 0.85000002384185791015625, 0.449999988079071044921875) * star) * 2.0);
    float a = max(inside, star);
    vec3 halo = ((vec3(1.0, 0.62000000476837158203125, 0.300000011920928955078125) * ubuf.lightsOn) * 0.119999997317790985107421875) * exp((-length(q - vec2(cx, top + (hgt * 0.550000011920928955078125)))) / 0.070000000298023223876953125);
    return vec4((c * a) + halo, a);
}

vec4 over(vec4 top, vec4 bot)
{
    return top + (bot * (1.0 - top.w));
}

vec4 houses(vec2 q, vec3 Lbase)
{
    float i = floor(q.x / 0.36000001430511474609375);
    vec2 param = vec2(i, 3.2999999523162841796875);
    float _870 = hash(param);
    float h1 = _870;
    vec2 param_1 = vec2(i, 5.900000095367431640625);
    float _876 = hash(param_1);
    float h2 = _876;
    vec2 param_2 = vec2(i, 7.099999904632568359375);
    float _882 = hash(param_2);
    float h3 = _882;
    float hw = 0.36000001430511474609375 * (0.23999999463558197021484375 + (0.20000000298023223876953125 * h1));
    float cx = ((i + 0.5) * 0.36000001430511474609375) + ((h2 - 0.5) * ((0.36000001430511474609375 - (2.0 * hw)) - 0.0199999995529651641845703125));
    float base = 0.800000011920928955078125 - (h3 * 0.006000000052154064178466796875);
    float wallH = 0.07500000298023223876953125 + (0.070000000298023223876953125 * h2);
    float roofH = hw * (0.85000002384185791015625 + (0.300000011920928955078125 * h3));
    float wallTop = base - wallH;
    float lx = q.x - cx;
    float alx = abs(lx);
    float ov = hw * 0.2199999988079071044921875;
    float roofLine = (wallTop - roofH) + ((alx * roofH) / hw);
    vec2 param_3 = vec2(q.x * 150.0, i);
    float snowT = (ubuf.snow * 0.02199999988079071044921875) * (0.85000002384185791015625 + (0.300000011920928955078125 * _noise(param_3)));
    vec2 param_4 = q;
    vec2 param_5 = vec2(cx - hw, wallTop);
    vec2 param_6 = vec2(cx + hw, base);
    float wall = box(param_4, param_5, param_6);
    float gable = (step(alx, hw) * smoothstep(roofLine - PX, roofLine + PX, q.y)) * step(q.y, wallTop + PX);
    float inRoofX = step(alx, hw + ov);
    float roof = (inRoofX * smoothstep((roofLine - 0.010999999940395355224609375) - PX, (roofLine - 0.010999999940395355224609375) + PX, q.y)) * smoothstep(roofLine + PX, roofLine - PX, q.y);
    float roofSnow = ((inRoofX * step(0.0199999995529651641845703125, ubuf.snow)) * smoothstep(((roofLine - 0.010999999940395355224609375) - snowT) - PX, ((roofLine - 0.010999999940395355224609375) - snowT) + PX, q.y)) * step(q.y, (roofLine - 0.010999999940395355224609375) + PX);
    float chx = cx + ((hw * 0.449999988079071044921875) * ((h1 > 0.5) ? 1.0 : (-1.0)));
    float chTop = (((wallTop - roofH) + ((abs(chx - cx) * roofH) / hw)) - 0.010999999940395355224609375) - 0.02999999932944774627685546875;
    vec2 param_7 = q;
    vec2 param_8 = vec2(chx - 0.008000000379979610443115234375, chTop);
    vec2 param_9 = vec2(chx + 0.008000000379979610443115234375, chTop + 0.039999999105930328369140625);
    float chim = step(0.3499999940395355224609375, h3) * box(param_7, param_8, param_9);
    float chimSnow = (chim * step(0.0199999995529651641845703125, ubuf.snow)) * step(q.y, chTop + (snowT * 0.60000002384185791015625));
    float solid = max(max(max(wall, gable), max(roof, roofSnow)), chim);
    if (solid < 0.001000000047497451305389404296875)
    {
        return vec4(0.0);
    }
    vec3 L = Lbase;
    vec2 param_10 = vec2(i, 11.69999980926513671875);
    float _1133 = hash(param_10);
    float hc4 = _1133;
    vec3 _1137;
    if (hc4 < 0.300000011920928955078125)
    {
        _1137 = vec3(0.89999997615814208984375, 0.87999999523162841796875, 0.819999992847442626953125);
    }
    else
    {
        vec3 _1146;
        if (hc4 < 0.5)
        {
            _1146 = vec3(0.939999997615814208984375, 0.839999973773956298828125, 0.579999983310699462890625);
        }
        else
        {
            vec3 _1156;
            if (hc4 < 0.64999997615814208984375)
            {
                _1156 = vec3(0.7799999713897705078125, 0.86000001430511474609375, 0.800000011920928955078125);
            }
            else
            {
                bvec3 _1170 = bvec3(hc4 < 0.800000011920928955078125);
                _1156 = vec3(_1170.x ? vec3(0.920000016689300537109375, 0.7799999713897705078125, 0.7200000286102294921875).x : vec3(0.800000011920928955078125, 0.839999973773956298828125, 0.89999997615814208984375).x, _1170.y ? vec3(0.920000016689300537109375, 0.7799999713897705078125, 0.7200000286102294921875).y : vec3(0.800000011920928955078125, 0.839999973773956298828125, 0.89999997615814208984375).y, _1170.z ? vec3(0.920000016689300537109375, 0.7799999713897705078125, 0.7200000286102294921875).z : vec3(0.800000011920928955078125, 0.839999973773956298828125, 0.89999997615814208984375).z);
            }
            _1146 = _1156;
        }
        _1137 = _1146;
    }
    vec3 plaster = _1137;
    vec3 timber = vec3(0.20000000298023223876953125, 0.119999997317790985107421875, 0.070000000298023223876953125);
    vec2 param_11 = q * vec2(500.0);
    vec3 c = plaster * (0.89999997615814208984375 + (0.119999997317790985107421875 * _noise(param_11)));
    float stone = step(base - (wallH * 0.37999999523162841796875), q.y) * wall;
    vec2 param_12 = floor(q * vec2(180.0, 300.0));
    vec3 stoneCol = vec3(0.449999988079071044921875, 0.430000007152557373046875, 0.4000000059604644775390625) * (0.75 + (0.3499999940395355224609375 * _noise(param_12)));
    c = mix(c, stoneCol, vec3(stone));
    float upper = (1.0 - stone) * max(wall, gable);
    float tv = step((abs(fract((lx / (hw * 0.5)) + 0.5) - 0.5) * hw) * 0.5, 0.001599999959580600261688232421875);
    float th = step(abs(q.y - wallTop), 0.00179999996908009052276611328125) + step(abs(q.y - (base - (wallH * 0.37999999523162841796875))), 0.00179999996908009052276611328125);
    float diag = step((abs(fract((lx + (q.y - wallTop)) / (hw * 0.5)) - 0.5) * hw) * 0.5, 0.001300000003539025783538818359375) * gable;
    c = mix(c, timber, vec3(clamp(((tv + th) + diag) * upper, 0.0, 1.0)));
    float balY = base - (wallH * 0.4000000059604644775390625);
    vec2 param_13 = q;
    vec2 param_14 = vec2((cx - hw) - 0.0040000001899898052215576171875, balY - 0.01400000043213367462158203125);
    vec2 param_15 = vec2((cx + hw) + 0.0040000001899898052215576171875, balY);
    float balcony = box(param_13, param_14, param_15);
    float slat = step(0.5, fract(q.x * 220.0));
    c = mix(c, timber * (0.800000011920928955078125 + (0.4000000059604644775390625 * slat)), vec3(balcony));
    vec2 param_16 = q;
    vec2 param_17 = vec2((cx - hw) - 0.0040000001899898052215576171875, (balY - 0.01400000043213367462158203125) - (snowT * 0.4000000059604644775390625));
    vec2 param_18 = vec2((cx + hw) + 0.0040000001899898052215576171875, balY - 0.01400000043213367462158203125);
    float balSnow = step(0.0199999995529651641845703125, ubuf.snow) * box(param_16, param_17, param_18);
    vec3 emit = vec3(0.0);
    float row = (q.y < balY) ? 0.0 : 1.0;
    float _1365;
    if (row < 0.5)
    {
        _1365 = wallTop + (((balY - 0.01400000043213367462158203125) - wallTop) * 0.5);
    }
    else
    {
        _1365 = base - (wallH * 0.20000000298023223876953125);
    }
    float wy = _1365;
    float k = clamp(floor((((lx / hw) + 0.800000011920928955078125) / 0.4000000059604644775390625) + 0.5), 0.0, 4.0);
    float wxl = (-0.800000011920928955078125) + (0.4000000059604644775390625 * k);
    bool isDoor = (row > 0.5) && (k == 2.0);
    float wx = cx + (wxl * hw);
    vec2 wsz = vec2(0.0074999998323619365692138671875, 0.00999999977648258209228515625);
    if (q.y < wallTop)
    {
        wx = cx;
        wy = wallTop - (roofH * 0.37999999523162841796875);
        k = 7.0;
        row = 2.0;
    }
    float _1425;
    if (isDoor)
    {
        _1425 = 0.0;
    }
    else
    {
        vec2 param_19 = q;
        vec2 param_20 = vec2(wx - wsz.x, wy - wsz.y);
        vec2 param_21 = vec2(wx + wsz.x, wy + wsz.y);
        _1425 = box(param_19, param_20, param_21) * max(wall, gable);
    }
    float win = _1425;
    float _1459;
    if (isDoor)
    {
        _1459 = 0.0;
    }
    else
    {
        vec2 param_22 = q;
        vec2 param_23 = vec2(wx - (wsz.x * 2.0), wy - wsz.y);
        vec2 param_24 = vec2((wx - wsz.x) - 0.001000000047497451305389404296875, wy + wsz.y);
        vec2 param_25 = q;
        vec2 param_26 = vec2((wx + wsz.x) + 0.001000000047497451305389404296875, wy - wsz.y);
        vec2 param_27 = vec2(wx + (wsz.x * 2.0), wy + wsz.y);
        _1459 = box(param_22, param_23, param_24) + box(param_25, param_26, param_27);
    }
    float shutter = _1459;
    vec3 shutterCol = mix(vec3(0.119999997317790985107421875, 0.2800000011920928955078125, 0.1599999964237213134765625), vec3(0.449999988079071044921875, 0.100000001490116119384765625, 0.07999999821186065673828125), vec3(step(0.5, h3)));
    c = mix(c, shutterCol, vec3(clamp(shutter, 0.0, 1.0) * max(wall, gable)));
    vec2 param_28 = vec2((i * 13.0) + k, row + (floor(ubuf.time / 900.0) * 7.0));
    float _1550 = hash(param_28);
    float litH = _1550;
    float lit = step(0.300000011920928955078125, litH) * ubuf.lightsOn;
    vec2 wl = (q - vec2(wx, wy)) / wsz;
    float mull = step(abs(wl.x), 0.07999999821186065673828125) + step(abs(wl.y), 0.07999999821186065673828125);
    vec3 glass = mix(ubuf.horCol * 0.3499999940395355224609375, (vec3(1.0, 0.62000000476837158203125, 0.300000011920928955078125) * (1.10000002384185791015625 - (0.4000000059604644775390625 * wl.y))) * (0.800000011920928955078125 + (0.4000000059604644775390625 * litH)), vec3(lit));
    c = mix(c, mix(glass, timber * 0.5, vec3(clamp(mull, 0.0, 1.0))), vec3(win));
    emit += (((glass * win) * lit) * 0.60000002384185791015625);
    vec2 param_29 = q;
    vec2 param_30 = vec2(wx - (wsz.x * 1.2999999523162841796875), wy + wsz.y);
    vec2 param_31 = vec2(wx + (wsz.x * 1.2999999523162841796875), ((wy + wsz.y) + 0.00200000009499490261077880859375) + (ubuf.snow * 0.0030000000260770320892333984375));
    float sill = step(0.0199999995529651641845703125, ubuf.snow) * box(param_29, param_30, param_31);
    vec2 dw = (q - vec2(wx, wy)) / vec2(0.02999999932944774627685546875, 0.02500000037252902984619140625);
    vec3 spill = ((vec3(1.0, 0.62000000476837158203125, 0.300000011920928955078125) * lit) * 0.3499999940395355224609375) * exp(-dot(dw, dw));
    float _1668;
    if (isDoor)
    {
        vec2 param_32 = q;
        vec2 param_33 = vec2(cx - 0.0089999996125698089599609375, base - 0.0320000015199184417724609375);
        vec2 param_34 = vec2(cx + 0.0089999996125698089599609375, base);
        _1668 = box(param_32, param_33, param_34);
    }
    else
    {
        _1668 = 0.0;
    }
    float door = _1668;
    c = mix(c, timber * 0.800000011920928955078125, vec3(door));
    vec2 lan = vec2(cx + 0.01600000075995922088623046875, base - 0.03599999845027923583984375);
    float lanD = length(q - lan);
    emit += ((vec3(1.0, 0.62000000476837158203125, 0.300000011920928955078125) * ubuf.lightsOn) * (smoothstep(0.0035000001080334186553955078125, 0.00200000009499490261077880859375, lanD) * 1.5));
    spill += (((vec3(1.0, 0.62000000476837158203125, 0.300000011920928955078125) * ubuf.lightsOn) * 0.5) * exp((-lanD) / 0.017999999225139617919921875));
    if ((ubuf.holiday == 1.0) && isDoor)
    {
        float r = length((q - vec2(cx, base - 0.02199999988079071044921875)) * vec2(1.0));
        float ring = smoothstep(0.0024999999441206455230712890625, 0.00150000001303851604461669921875, abs(r - 0.006000000052154064178466796875));
        c = mix(c, vec3(0.0500000007450580596923828125, 0.2199999988079071044921875, 0.07999999821186065673828125), vec3(ring));
        float berries = ring * step(0.800000011920928955078125, fract(atan((q.y - base) + 0.02199999988079071044921875, q.x - cx) * 2.0));
        c = mix(c, vec3(0.699999988079071044921875, 0.0500000007450580596923828125, 0.0500000007450580596923828125), vec3(berries));
    }
    vec3 roofCol = mix(vec3(0.2199999988079071044921875, 0.0900000035762786865234375, 0.0599999986588954925537109375), vec3(0.1599999964237213134765625, 0.1500000059604644775390625, 0.1500000059604644775390625), vec3(step(0.550000011920928955078125, h1)));
    roofCol *= (0.800000011920928955078125 + (0.300000011920928955078125 * step(0.5, fract((q.x * 260.0) + (floor(q.y * 400.0) * 0.5)))));
    c = mix(c, roofCol, vec3(roof * (1.0 - gable)));
    c = mix(c, vec3(0.4199999868869781494140625, 0.36000001430511474609375, 0.3300000131130218505859375), vec3(chim));
    float anySnow = clamp(((roofSnow + chimSnow) + balSnow) + sill, 0.0, 1.0);
    vec2 param_35 = q * 600.0;
    c = mix(c, vec3(0.89999997615814208984375, 0.930000007152557373046875, 0.9700000286102294921875) * (0.920000016689300537109375 + (0.100000001490116119384765625 * _noise(param_35))), vec3(anySnow));
    float topLit = clamp(roof + anySnow, 0.0, 1.0);
    vec3 light = ((L * 1.60000002384185791015625) + ((ubuf.sunCol * sunAmt()) * mix(0.300000011920928955078125, 0.75, topLit))) + spill;
    c *= light;
    c += emit;
    float onEave = inRoofX * smoothstep(0.0035000001080334186553955078125, 0.00120000005699694156646728515625, abs((q.y - roofLine) - 0.00150000001303851604461669921875));
    float bulbs = (step(0.5, ubuf.holiday) * onEave) * smoothstep(0.319999992847442626953125, 0.119999997317790985107421875, abs(fract(q.x / 0.0074999998323619365692138671875) - 0.5));
    float param_36 = floor(q.x / 0.0074999998323619365692138671875);
    vec3 hc = palette(param_36);
    vec3 eaveGlow = (hc * bulbs) * (0.5 + (1.60000002384185791015625 * ubuf.lightsOn));
    c = mix(c, eaveGlow, vec3(bulbs * 0.85000002384185791015625));
    float a = max(solid, bulbs);
    vec3 halo = (hc * (((step(0.5, ubuf.holiday) * ubuf.lightsOn) * inRoofX) * 0.119999997317790985107421875)) * exp((-abs(q.y - roofLine)) / 0.006000000052154064178466796875);
    if (ubuf.holiday == 2.0)
    {
        vec2 jp = vec2(cx - 0.0199999995529651641845703125, base - 0.0040000001899898052215576171875);
        float jd = length((q - jp) * vec2(1.0, 1.25));
        float pumpkin = smoothstep(0.0054999999701976776123046875, 0.00449999980628490447998046875, jd);
        vec3 pc = (vec3(0.85000002384185791015625, 0.37999999523162841796875, 0.0500000007450580596923828125) * light) * 0.800000011920928955078125;
        float face = ((step(abs((q.y - jp.y) + 0.0005000000237487256526947021484375), 0.00120000005699694156646728515625) * step(abs(q.x - jp.x), 0.0030000000260770320892333984375)) + step(length((q - jp) + vec2(0.00179999996908009052276611328125, 0.002199999988079071044921875)), 0.001000000047497451305389404296875)) + step(length((q - jp) + vec2(-0.00179999996908009052276611328125, 0.002199999988079071044921875)), 0.001000000047497451305389404296875);
        pc = mix(pc, vec3(1.0, 0.699999988079071044921875, 0.20000000298023223876953125) * (0.60000002384185791015625 + ubuf.lightsOn), vec3(clamp(face, 0.0, 1.0)));
        c = mix(c, pc, vec3(pumpkin));
        a = max(a, pumpkin);
        halo += (((vec3(1.0, 0.5, 0.100000001490116119384765625) * ubuf.lightsOn) * 0.25) * exp((-jd) / 0.01200000010430812835693359375));
    }
    return vec4((c * a) + halo, a);
}

vec4 lamps(vec2 q, vec3 L)
{
    float k = floor(((q.x - 0.07999999821186065673828125) / 0.62000000476837158203125) + 0.5);
    float param = k;
    vec2 lp = lampPos(param);
    vec2 param_1 = q;
    vec2 param_2 = vec2(lp.x - 0.00200000009499490261077880859375, lp.y - 0.085000000894069671630859375);
    vec2 param_3 = vec2(lp.x + 0.00200000009499490261077880859375, lp.y);
    float pole = box(param_1, param_2, param_3);
    vec2 head = lp - vec2(0.0, 0.092000000178813934326171875);
    vec2 param_4 = q;
    vec2 param_5 = head - vec2(0.007000000216066837310791015625, 0.00999999977648258209228515625);
    vec2 param_6 = head + vec2(0.007000000216066837310791015625, 0.00999999977648258209228515625);
    float lantern = box(param_4, param_5, param_6);
    vec2 param_7 = q;
    vec2 param_8 = head - vec2(0.0089999996125698089599609375, 0.013500000350177288055419921875);
    vec2 param_9 = head + vec2(0.0089999996125698089599609375, -0.00850000046193599700927734375);
    float cap = box(param_7, param_8, param_9);
    vec2 param_10 = q;
    vec2 param_11 = head - vec2(0.0062000001780688762664794921875, 0.00850000046193599700927734375 + (ubuf.snow * 0.0040000001899898052215576171875));
    vec2 param_12 = head + vec2(0.0062000001780688762664794921875, -0.00850000046193599700927734375);
    float capSnow = step(0.0199999995529651641845703125, ubuf.snow) * box(param_10, param_11, param_12);
    vec3 c = vec3(0.02999999932944774627685546875) * L;
    c = mix(c, mix(vec3(0.25, 0.25, 0.2199999988079071044921875) * L, vec3(1.60000002384185791015625, 1.3120000362396240234375, 0.800000011920928955078125), vec3(ubuf.lightsOn)), vec3(lantern));
    c = mix(c, (vec3(0.89999997615814208984375, 0.930000007152557373046875, 0.9700000286102294921875) * L) * 1.2000000476837158203125, vec3(capSnow));
    float a = clamp(((pole + lantern) + cap) + capSnow, 0.0, 1.0);
    float d = length(q - head);
    vec3 halo = (vec3(1.0, 0.62000000476837158203125, 0.300000011920928955078125) * ubuf.lightsOn) * ((exp((-d) / 0.014999999664723873138427734375) * 0.699999988079071044921875) + (exp((-d) / 0.070000000298023223876953125) * 0.180000007152557373046875));
    return vec4((c * a) + halo, a);
}

vec4 village(vec2 q, float aspect)
{
    vec2 param = q;
    vec3 L = ambient() + lampLight(param);
    vec2 param_1 = q;
    vec3 param_2 = L + ((ubuf.sunCol * sunAmt()) * 0.4000000059604644775390625);
    vec4 o = trees(param_1, param_2);
    if (ubuf.holiday == 1.0)
    {
        vec2 param_3 = q;
        vec3 param_4 = L + ((ubuf.sunCol * sunAmt()) * 0.4000000059604644775390625);
        float param_5 = aspect;
        vec4 param_6 = townTree(param_3, param_4, param_5);
        vec4 param_7 = o;
        o = over(param_6, param_7);
    }
    vec2 param_8 = q;
    vec3 param_9 = L;
    vec4 param_10 = houses(param_8, param_9);
    vec4 param_11 = o;
    o = over(param_10, param_11);
    vec2 param_12 = q;
    vec3 param_13 = L;
    vec4 param_14 = lamps(param_12, param_13);
    vec4 param_15 = o;
    o = over(param_14, param_15);
    return o;
}

float fbm(inout vec2 p)
{
    float v = 0.0;
    float a = 0.5;
    mat2 m = mat2(vec2(1.60000002384185791015625, 1.2000000476837158203125), vec2(-1.2000000476837158203125, 1.60000002384185791015625));
    for (int i = 0; i < 5; i++)
    {
        vec2 param = p;
        v += (a * _noise(param));
        p = m * p;
        a *= 0.5;
    }
    return v;
}

vec2 ripple(vec2 g)
{
    vec2 off = vec2(0.0);
    for (int l = 0; l < 2; l++)
    {
        vec2 gg = g * (6.0 + (float(l) * 3.0));
        vec2 cell = floor(gg);
        vec2 param = cell;
        float _2282 = hash(param);
        vec2 param_1 = cell + vec2(9.1000003814697265625);
        float _2288 = hash(param_1);
        vec2 f = (fract(gg) - vec2(0.5)) - ((vec2(_2282, _2288) - vec2(0.5)) * 0.5);
        vec2 param_2 = cell + vec2(2.0);
        float _2301 = hash(param_2);
        vec2 param_3 = cell + vec2(5.0);
        float _2310 = hash(param_3);
        float t = fract((ubuf.time * (0.89999997615814208984375 + (_2301 * 0.60000002384185791015625))) + _2310);
        float r = length(f);
        float wave = (sin((r - (t * 0.449999988079071044921875)) * 70.0) * smoothstep((0.449999988079071044921875 * t) + 0.07999999821186065673828125, 0.449999988079071044921875 * t, r)) * (1.0 - t);
        off += (normalize(f + vec2(9.9999997473787516355514526367188e-05)) * wave);
    }
    return (off * 0.002199999988079071044921875) * ubuf.rain;
}

void main()
{
    vec2 uv = qt_TexCoord0;
    PX = 1.0 / ubuf.resolution.y;
    float aspect = ubuf.resolution.x / ubuf.resolution.y;
    vec2 q = vec2(uv.x * aspect, uv.y);
    float hy = horizonY();
    vec3 fogCol = mix(ubuf.horCol, vec3(dot(ubuf.horCol, vec3(0.333000004291534423828125))), vec3(ubuf.coverage * 0.75)) * 1.019999980926513671875;
    vec4 o = vec4(0.0);
    if (q.y < 0.801999986171722412109375)
    {
        vec2 param = q;
        float param_1 = aspect;
        o = village(param, param_1);
    }
    if (q.y >= 0.796000003814697265625)
    {
        float gz = max(q.y - hy, 0.001000000047497451305389404296875);
        vec2 g = vec2((q.x - (aspect * 0.5)) / gz, 1.0 / gz) * 0.02999999932944774627685546875;
        vec3 L = (ambient() * 1.7000000476837158203125) + vec3(0.00999999977648258209228515625);
        vec3 pools = vec3(0.0);
        float lk = floor((q.x - 0.07999999821186065673828125) / 0.62000000476837158203125);
        for (int j = 0; j <= 1; j++)
        {
            float param_2 = lk + float(j);
            vec2 lp = lampPos(param_2);
            vec2 d = (q - vec2(lp.x, lp.y + 0.0199999995529651641845703125)) / vec2(0.119999997317790985107421875, 0.0350000001490116119384765625);
            pools += (((vec3(1.0, 0.62000000476837158203125, 0.300000011920928955078125) * ubuf.lightsOn) * 0.89999997615814208984375) * exp(-dot(d, d)));
        }
        float curb = step(q.y, 0.810000002384185791015625);
        vec3 ground = mix(vec3(0.17000000178813934326171875, 0.16500000655651092529296875, 0.1599999964237213134765625), vec3(0.4199999868869781494140625, 0.4000000059604644775390625, 0.37000000476837158203125), vec3(curb));
        vec2 cb = g * vec2(14.0);
        float cob = smoothstep(0.4199999868869781494140625, 0.5, max(abs(fract(cb.x + (0.5 * floor(cb.y))) - 0.5), abs(fract(cb.y) - 0.5)));
        vec2 param_3 = floor(cb) * 1.7000000476837158203125;
        ground *= ((0.85000002384185791015625 + (0.25 * _noise(param_3))) * (1.0 - ((cob * 0.3499999940395355224609375) * (1.0 - curb))));
        vec3 lightG = (L + ((ubuf.sunCol * sunAmt()) * 0.60000002384185791015625)) + pools;
        float pTh = mix(0.800000011920928955078125, 0.519999980926513671875, ubuf.wetness);
        vec2 param_4 = (g * 1.2000000476837158203125) + vec2(3.099999904632568359375);
        float _2558 = fbm(param_4);
        float puddle = (smoothstep(pTh, pTh + 0.039999999105930328369140625, _2558) * step(0.1500000059604644775390625, ubuf.wetness)) * (1.0 - curb);
        float snowCover = smoothstep(0.0, 0.119999997317790985107421875, ubuf.snow);
        puddle *= (1.0 - snowCover);
        vec3 c = (ground * lightG) * mix(1.0, 0.5, ubuf.wetness * (1.0 - snowCover));
        float refl = (puddle * 0.85000002384185791015625) + (((ubuf.wetness * (1.0 - puddle)) * 0.2800000011920928955078125) * (1.0 - snowCover));
        if (refl > 0.00999999977648258209228515625)
        {
            vec2 param_5 = g;
            vec2 param_6 = g * 30.0;
            vec2 rq = (vec2(q.x, 1.60000002384185791015625 - q.y) + ripple(param_5)) + vec2(0.0, ((1.0 - puddle) * 0.0040000001899898052215576171875) * _noise(param_6));
            vec2 param_7 = rq;
            float param_8 = aspect;
            vec4 rv = village(param_7, param_8);
            vec3 skyR = mix(ubuf.horCol, ubuf.zenCol, vec3(clamp((0.800000011920928955078125 - rq.y) / 0.3499999940395355224609375, 0.0, 1.0))) * 0.89999997615814208984375;
            skyR = mix(skyR, fogCol, vec3(ubuf.coverage * 0.60000002384185791015625));
            vec3 rc = rv.xyz + (skyR * (1.0 - rv.w));
            float fres = 0.550000011920928955078125 + (0.449999988079071044921875 * smoothstep(0.300000011920928955078125, 0.0, q.y - 0.800000011920928955078125));
            c = mix(c, rc * 0.89999997615814208984375, vec3(refl * fres));
        }
        vec2 param_9 = g * 40.0;
        vec3 snowCol = (vec3(0.89999997615814208984375, 0.930000007152557373046875, 0.9700000286102294921875) * (0.89999997615814208984375 + (0.100000001490116119384765625 * _noise(param_9)))) * (lightG * 1.10000002384185791015625);
        vec2 param_10 = floor((q * ubuf.resolution.y) * 0.5);
        float _2694 = hash(param_10);
        float sparkle = step(0.9969999790191650390625, _2694) * ((ubuf.lightsOn * 0.800000011920928955078125) + sunAmt());
        snowCol += vec3(sparkle);
        vec2 param_11 = g * 8.0;
        c = mix(c, snowCol, vec3(snowCover * (0.85000002384185791015625 + (0.1500000059604644775390625 * _noise(param_11)))));
        float ga = smoothstep(0.796000003814697265625, 0.800000011920928955078125 + PX, q.y);
        o = vec4(mix(o.xyz, c, vec3(ga)), max(o.w, ga));
    }
    float f = clamp(ubuf.fog * 0.64999997615814208984375, 0.0, 1.0);
    vec4 _2745 = o;
    float _2749 = o.w;
    vec3 _2753 = mix(_2745.xyz, fogCol * _2749, vec3(f));
    o.x = _2753.x;
    o.y = _2753.y;
    o.z = _2753.z;
    fragColor = o * ubuf.qt_Opacity;
}

