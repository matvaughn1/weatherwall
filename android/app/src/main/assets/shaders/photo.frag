#version 300 es
precision highp float;
precision highp int;

struct buf
{
    mat4 qt_Matrix;
    float qt_Opacity;
    vec2 resolution;
    float photoAspect;
    float zoom;
    vec2 pan;
    float time;
    float relight;
    float dusk;
    float lightsOn;
    float snow;
    float snowing;
    float wetness;
    float rain;
    float fog;
    float flash;
    float windAmt;
    float windX;
    float gloom;
    float skyMix;
    vec3 fogCol;
    vec3 pal1;
    vec3 pal2;
    vec3 pal3;
    float decorOn;
    vec3 fwLight;
    float fwOn;
};

uniform buf ubuf;

uniform highp sampler2D photo;
uniform highp sampler2D maps;
uniform highp sampler2D maps2;
uniform highp sampler2D skyMask;
uniform highp sampler2D maps3;
uniform highp sampler2D liveSky;
uniform highp sampler2D props;
uniform highp sampler2D propsGlow;
uniform highp sampler2D decor;
uniform highp sampler2D fw;

in vec2 qt_TexCoord0;
layout(location = 0) out vec4 fragColor;

float luma(vec3 c)
{
    return dot(c, vec3(0.2989999949932098388671875, 0.58700001239776611328125, 0.114000000059604644775390625));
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
    float _109 = hash(param);
    vec2 param_1 = i + vec2(1.0, 0.0);
    float _116 = hash(param_1);
    vec2 param_2 = i + vec2(0.0, 1.0);
    float _124 = hash(param_2);
    vec2 param_3 = i + vec2(1.0);
    float _129 = hash(param_3);
    return mix(mix(_109, _116, u.x), mix(_124, _129, u.x), u.y);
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

float fogAmount(vec2 uv, float sa, float dist, out float wisp)
{
    vec2 q = vec2(uv.x * sa, uv.y);
    float dir = (ubuf.windX >= 0.0) ? 1.0 : (-1.0);
    float spd = 0.60000002384185791015625 + (ubuf.windAmt * 2.0);
    vec2 param = (q * vec2(1.10000002384185791015625, 3.0)) + vec2((((-ubuf.time) * 0.01200000010430812835693359375) * dir) * spd, 0.0);
    float _659 = fbm(param);
    float n1 = _659;
    vec2 param_1 = ((q * vec2(3.2000000476837158203125, 7.5)) + vec2((((-ubuf.time) * 0.02999999932944774627685546875) * dir) * spd, ubuf.time * 0.0040000001899898052215576171875)) + vec2(n1 * 1.39999997615814208984375);
    float _685 = fbm(param_1);
    float n2 = _685;
    float bank = (n1 * 0.60000002384185791015625) + (n2 * 0.5);
    float depthF = pow(dist, 0.550000011920928955078125);
    float low = smoothstep(0.300000011920928955078125, 0.89999997615814208984375, uv.y);
    float roll = ubuf.fog * 1.25;
    float amt = smoothstep(1.0499999523162841796875 - roll, 1.39999997615814208984375 - roll, ((depthF * 0.75) + (bank * 0.60000002384185791015625)) + (low * 0.1500000059604644775390625));
    amt *= (clamp(ubuf.fog * 1.14999997615814208984375, 0.0, 1.0) * (0.3499999940395355224609375 + (0.64999997615814208984375 * depthF)));
    vec2 param_2 = ((q * vec2(2.0, 6.0)) + vec2((((-ubuf.time) * 0.04500000178813934326171875) * dir) * spd, 0.0)) + vec2(7.0);
    float _751 = fbm(param_2);
    wisp = (smoothstep(0.550000011920928955078125, 0.85000002384185791015625, _751) * smoothstep(0.3499999940395355224609375, 0.800000011920928955078125, ubuf.fog)) * (1.0 - (depthF * 0.4000000059604644775390625));
    return clamp(amt, 0.0, 1.0) * (0.800000011920928955078125 + (0.20000000298023223876953125 * n2));
}

float rainStreaks(inout vec2 px, float colW, float spacing, float len, float width, float speed, float density, float seed)
{
    px.x += ((px.y * ubuf.windX) * 0.2199999988079071044921875);
    float col = floor(px.x / colW);
    vec2 param = vec2(col, seed);
    float _226 = hash(param);
    float y = (px.y - (ubuf.time * speed)) - (_226 * 7000.0);
    float row = floor(y / spacing);
    float fy = y - (row * spacing);
    vec2 id = vec2(col + (seed * 17.0), row);
    vec2 param_1 = id;
    float _251 = hash(param_1);
    if (_251 > density)
    {
        return 0.0;
    }
    vec2 param_2 = id + vec2(3.099999904632568359375);
    float _263 = hash(param_2);
    float h2 = _263;
    vec2 param_3 = id + vec2(7.69999980926513671875);
    float _270 = hash(param_3);
    float h3 = _270;
    float l = len * (0.64999997615814208984375 + (0.699999988079071044921875 * h2));
    float s0 = h3 * (spacing - l);
    float along = smoothstep(s0, s0 + (l * 0.3499999940395355224609375), fy) * smoothstep(s0 + l, s0 + (l * 0.550000011920928955078125), fy);
    vec2 param_4 = id + vec2(11.30000019073486328125);
    float _314 = hash(param_4);
    float x = ((col + 0.1500000059604644775390625) + (0.699999988079071044921875 * _314)) * colW;
    float dx = abs(px.x - x);
    float across = smoothstep(width + 0.800000011920928955078125, max(width - 0.800000011920928955078125, 0.0), dx);
    return (along * across) * (0.60000002384185791015625 + (0.4000000059604644775390625 * h2));
}

float splashes(vec2 px, float near, float rate)
{
    float cell = 26.0;
    vec2 id = floor(px / vec2(cell));
    vec2 f = px - (id * cell);
    vec2 param = id + vec2(0.37000000476837158203125);
    float _365 = hash(param);
    float h = _365;
    float cyc = (ubuf.time * rate) + (h * 13.0);
    float t = fract(cyc);
    float k = floor(cyc);
    if (t > 0.1599999964237213134765625)
    {
        return 0.0;
    }
    t /= 0.1599999964237213134765625;
    vec2 param_1 = id + vec2(k * 1.7000000476837158203125);
    float _399 = hash(param_1);
    vec2 param_2 = (id + vec2(k * 2.900000095367431640625)) + vec2(4.0);
    float _410 = hash(param_2);
    vec2 c = (vec2(0.20000000298023223876953125) + (vec2(_399, _410) * 0.60000002384185791015625)) * cell;
    vec2 d = f - c;
    float size = 1.5 + (6.0 * near);
    float r = size * sqrt(t);
    float ring = smoothstep(1.2000000476837158203125, 0.0, abs(length(d * vec2(1.0, 3.2000000476837158203125)) - r)) * ((d.y < 0.5) ? 1.0 : 0.25);
    vec2 up = d - vec2(0.0, ((((-size) * 1.39999997615814208984375) * t) * (1.0 - t)) * 2.0);
    float spray = smoothstep(1.10000002384185791015625, 0.20000000298023223876953125, length(up * vec2(0.800000011920928955078125, 1.0)));
    return ((ring * 0.800000011920928955078125) + (spray * 0.60000002384185791015625)) * (1.0 - t);
}

float snowFlakes(inout vec2 px, float cell, float radius, float blur, float speed, float density, float seed)
{
    px.y -= (ubuf.time * speed);
    px.x -= (((ubuf.time * speed) * ubuf.windX) * 0.699999988079071044921875);
    vec2 id = floor(px / vec2(cell));
    vec2 f = px - (id * cell);
    vec2 param = id + vec2(seed);
    float _516 = hash(param);
    float h = _516;
    if (h > density)
    {
        return 0.0;
    }
    vec2 param_1 = (id + vec2(seed)) + vec2(1.2999999523162841796875);
    float _534 = hash(param_1);
    vec2 param_2 = (id + vec2(seed)) + vec2(2.7000000476837158203125);
    float _543 = hash(param_2);
    vec2 c = (vec2(0.300000011920928955078125) + (vec2(_534, _543) * 0.4000000059604644775390625)) * cell;
    c.x += ((sin((ubuf.time * (0.699999988079071044921875 + h)) + (h * 30.0)) * cell) * 0.1599999964237213134765625);
    c.y += ((cos(((ubuf.time * (0.5 + h)) * 0.800000011920928955078125) + (h * 17.0)) * cell) * 0.070000000298023223876953125);
    vec2 param_3 = (id + vec2(seed)) + vec2(5.099999904632568359375);
    float _595 = hash(param_3);
    float r = radius * (0.550000011920928955078125 + (0.89999997615814208984375 * _595));
    float d = length(f - c);
    return smoothstep(r + blur, max(r - blur, 0.0), d) * (0.699999988079071044921875 + ((0.300000011920928955078125 * h) / max(density, 0.00999999977648258209228515625)));
}

void main()
{
    vec2 uv = qt_TexCoord0;
    float sa = ubuf.resolution.x / ubuf.resolution.y;
    vec2 px = uv * ubuf.resolution;
    vec2 puv = uv;
    if (ubuf.photoAspect > sa)
    {
        puv.x = 0.5 + (((uv.x - 0.5) * sa) / ubuf.photoAspect);
    }
    else
    {
        puv.y = 0.5 + (((uv.y - 0.5) * ubuf.photoAspect) / sa);
    }
    puv = (vec2(0.5) + ((puv - vec2(0.5)) / vec2(ubuf.zoom))) + ubuf.pan;
    vec3 c = texture(photo, puv).xyz;
    vec4 m = texture(maps, puv);
    vec4 m2 = texture(maps2, puv);
    float sky = texture(skyMask, puv).x;
    float dist = max(mix(m.x, min(m.x, 0.60000002384185791015625), clamp((m.y - sky) * 1.5, 0.0, 1.0)), sky);
    float ground = m.z * (1.0 - sky);
    float water = texture(maps3, puv).x * (1.0 - sky);
    float up = m2.x;
    float lights = m2.y;
    float mirrorY = m2.z;
    vec3 param = c;
    float lum = luma(param);
    float near = 1.0 - dist;
    if (ubuf.skyMix > 0.0)
    {
        c = mix(c, texture(liveSky, vec2(uv.x, uv.y * 0.4199999868869781494140625)).xyz, vec3(sky * ubuf.skyMix));
    }
    vec4 _931;
    if (ubuf.decorOn > 0.0)
    {
        _931 = texture(props, puv);
    }
    else
    {
        _931 = vec4(0.0);
    }
    vec4 pr = _931;
    if (pr.w > 0.0040000001899898052215576171875)
    {
        float amb = 0.0;
        for (int i = 0; i < 4; i++)
        {
            vec2 o = vec2(cos((float(i) * 1.57000005245208740234375) + 0.800000011920928955078125), sin((float(i) * 1.57000005245208740234375) + 0.800000011920928955078125)) * 0.02999999932944774627685546875;
            vec3 param_1 = texture(photo, puv + o).xyz;
            amb += luma(param_1);
        }
        amb /= 4.0;
        c = (c * (1.0 - pr.w)) + (pr.xyz * clamp(0.3499999940395355224609375 + (amb * 1.25), 0.3499999940395355224609375, 1.25));
        vec3 param_2 = c;
        lum = luma(param_2);
    }
    float wetG = (ground * ubuf.wetness) * (1.0 - ubuf.snow);
    float wetW = water * ubuf.rain;
    if (((wetG + wetW) > 0.00999999977648258209228515625) && (mirrorY > 0.0))
    {
        float th = mix(0.7799999713897705078125, 0.5, ubuf.wetness);
        vec2 param_3 = (puv * vec2(7.0, 22.0)) + vec2(4.0);
        float _1043 = fbm(param_3);
        float puddle = smoothstep(th, th + 0.0500000007450580596923828125, _1043) * step(0.300000011920928955078125, ubuf.wetness);
        vec2 rp = puv * vec2(60.0, 140.0);
        vec2 cell = floor(rp);
        vec2 f = fract(rp) - vec2(0.5);
        vec2 param_4 = cell;
        float _1069 = hash(param_4);
        float t = fract((ubuf.time * 1.10000002384185791015625) + _1069);
        float ring = (sin((length(f) - (t * 0.5)) * 40.0) * smoothstep((0.5 * t) + 0.100000001490116119384765625, 0.5 * t, length(f))) * (1.0 - t);
        vec2 rq = vec2(puv.x, (2.0 * mirrorY) - puv.y) + (((vec2(ring) * 0.00200000009499490261077880859375) * ubuf.rain) * puddle);
        vec3 refl = texture(photo, rq).xyz;
        if (ubuf.skyMix > 0.0)
        {
            refl = mix(refl, texture(liveSky, vec2(uv.x, clamp(rq.y, 0.0, 1.0) * 0.4199999868869781494140625)).xyz, vec3(texture(skyMask, rq).x * ubuf.skyMix));
        }
        c *= (1.0 - (0.449999988079071044921875 * wetG));
        vec3 param_5 = c;
        c = mix(c, (c * 1.14999997615814208984375) + ((c - vec3(luma(param_5))) * 0.25), vec3(wetG));
        float r = (((puddle * 0.75) + 0.180000007152557373046875) * wetG) * (0.550000011920928955078125 + (0.449999988079071044921875 * dist));
        c = mix(c, refl * 0.85000002384185791015625, vec3(r));
    }
    vec3 param_6 = c;
    c = mix(c, (vec3(luma(param_6)) * vec3(0.920000016689300537109375, 0.949999988079071044921875, 1.0)) * 0.800000011920928955078125, vec3(ubuf.gloom * 0.60000002384185791015625));
    vec3 param_7 = c;
    c = mix(c, (vec3(luma(param_7)) * 0.89999997615814208984375) + (ubuf.fogCol * 0.07999999821186065673828125), vec3(ubuf.rain * 0.25));
    c = mix(c, c * vec3(1.17999994754791259765625, 0.920000016689300537109375, 0.7200000286102294921875), vec3(ubuf.dusk * 0.550000011920928955078125));
    vec3 nightC = (c * vec3(0.100000001490116119384765625, 0.12999999523162841796875, 0.2199999988079071044921875)) + vec3(0.0040000001899898052215576171875, 0.006000000052154064178466796875, 0.01200000010430812835693359375);
    vec2 param_8 = floor(puv * vec2(90.0, 60.0));
    float _1241 = hash(param_8);
    float litHash = _1241;
    vec3 windowCol = (vec3(1.0, 0.63999998569488525390625, 0.319999992847442626953125) * (0.75 + (0.5 * litHash))) * step(0.25, litHash);
    nightC = mix(nightC, windowCol * 1.10000002384185791015625, vec3(lights * step(0.300000011920928955078125, lights)));
    c = mix(c, nightC, vec3(ubuf.relight));
    float rad = 0.006000000052154064178466796875 * ((1.0 + (ubuf.fog * 2.0)) + (ubuf.rain * 1.5));
    float glow = 0.0;
    for (int i_1 = 0; i_1 < 8; i_1++)
    {
        float a = float(i_1) * 0.785000026226043701171875;
        glow += texture(maps2, puv + (vec2(cos(a), (sin(a) * sa) / ubuf.photoAspect) * rad)).y;
        glow += (texture(maps2, puv + ((vec2(cos(a + 0.4000000059604644775390625), (sin(a + 0.4000000059604644775390625) * sa) / ubuf.photoAspect) * rad) * 2.5)).y * 0.60000002384185791015625);
    }
    c += (((((vec3(1.0, 0.63999998569488525390625, 0.319999992847442626953125) * glow) / vec3(12.80000019073486328125)) * ubuf.lightsOn) * 0.5) * ((1.0 + ubuf.fog) + ubuf.rain));
    vec2 param_9 = puv * vec2(30.0, 55.0);
    float _1363 = fbm(param_9);
    vec2 param_10 = puv * vec2(420.0, 600.0);
    float patchy = (_1363 * 0.60000002384185791015625) + (_noise(param_10) * 0.4000000059604644775390625);
    float flatG = max(ground * 0.85000002384185791015625, smoothstep(0.449999988079071044921875, 0.89999997615814208984375, dist) * 0.60000002384185791015625);
    float sn = ((ubuf.snow * clamp(max(flatG, smoothstep(0.300000011920928955078125, 0.89999997615814208984375, up) * 0.800000011920928955078125) + ((patchy - 0.5) * 0.5), 0.0, 1.0)) * (1.0 - sky)) * (1.0 - water);
    float shade = 0.5 + (0.75 * lum);
    float snowLight = shade * mix(1.0, 0.1599999964237213134765625, max(ubuf.relight, ubuf.lightsOn * 0.800000011920928955078125));
    vec3 snowC = (vec3(0.89999997615814208984375, 0.930000007152557373046875, 0.980000019073486328125) * snowLight) + ((((vec3(1.0, 0.63999998569488525390625, 0.319999992847442626953125) * glow) / vec3(12.80000019073486328125)) * ubuf.lightsOn) * 0.60000002384185791015625);
    c = mix(c, snowC, vec3(clamp(sn * 1.14999997615814208984375, 0.0, 0.87999999523162841796875)));
    if (ubuf.decorOn > 0.0)
    {
        c += (((texture(propsGlow, puv).xyz * 2.0) * (0.119999997317790985107421875 + (0.87999999523162841796875 * max(ubuf.lightsOn, ubuf.relight)))) * (1.0 + (ubuf.fog * 0.5)));
    }
    if (ubuf.decorOn > 0.0)
    {
        vec4 dc = texture(decor, puv);
        if ((dc.x + dc.z) > 0.0030000000260770320892333984375)
        {
            vec3 _1488;
            if (dc.y < 0.25)
            {
                _1488 = ubuf.pal1;
            }
            else
            {
                vec3 _1498;
                if (dc.y < 0.75)
                {
                    _1498 = ubuf.pal2;
                }
                else
                {
                    _1498 = ubuf.pal3;
                }
                _1488 = _1498;
            }
            vec3 bc = _1488;
            vec2 param_11 = floor(puv * vec2(700.0, 400.0));
            float _1518 = hash(param_11);
            float ph = _1518;
            float tw = 0.75 + (0.25 * sin((ubuf.time * (0.60000002384185791015625 + (ph * 1.2000000476837158203125))) + (ph * 40.0)));
            float on = (ubuf.decorOn * (0.3499999940395355224609375 + (0.64999997615814208984375 * ubuf.lightsOn))) * tw;
            c = mix(c, mix(bc, vec3(1.0), vec3(0.3499999940395355224609375)) * 1.39999997615814208984375, vec3(dc.x * on));
            c += ((((bc * dc.z) * on) * (0.25 + (ubuf.lightsOn * 0.3499999940395355224609375))) * (1.0 + ubuf.fog));
        }
    }
    if (ubuf.fwOn > 0.0)
    {
        float open = max(sky, smoothstep(0.87999999523162841796875, 0.980000019073486328125, dist));
        c += (texture(fw, uv).xyz * open);
        float facing = 0.3499999940395355224609375 + (0.64999997615814208984375 * smoothstep(0.0, 0.60000002384185791015625, 1.0 - up));
        c += ((((ubuf.fwLight * (1.0 - sky)) * (vec3(0.0500000007450580596923828125) + (c * 1.60000002384185791015625))) * facing) * (1.0 - (dist * 0.5)));
        c += ((ubuf.fwLight * sky) * 0.0599999986588954925537109375);
        if ((water > 0.0500000007450580596923828125) && (mirrorY > 0.0))
        {
            float fy = 0.5 + (((mirrorY - ubuf.pan.y) - 0.5) * ubuf.zoom);
            float _1646;
            if (ubuf.photoAspect > sa)
            {
                _1646 = fy;
            }
            else
            {
                _1646 = 0.5 + (((fy - 0.5) * sa) / ubuf.photoAspect);
            }
            float my = _1646;
            vec2 param_12 = (px * vec2(0.00999999977648258209228515625, 0.20000000298023223876953125)) + vec2(ubuf.time * 0.699999988079071044921875);
            vec2 rq_1 = vec2(uv.x + ((_noise(param_12) - 0.5) * 0.006000000052154064178466796875), (2.0 * my) - uv.y);
            c += ((texture(fw, rq_1).xyz * water) * 0.5);
        }
    }
    c += ((vec3(0.85000002384185791015625, 0.89999997615814208984375, 1.0) * ubuf.flash) * ((sky * 0.89999997615814208984375) + 0.20000000298023223876953125));
    float wisp = 0.0;
    float _1708;
    if (ubuf.fog > 0.001000000047497451305389404296875)
    {
        vec2 param_13 = uv;
        float param_14 = sa;
        float param_15 = dist;
        float param_16;
        float _1718 = fogAmount(param_13, param_14, param_15, param_16);
        wisp = param_16;
        _1708 = _1718;
    }
    else
    {
        _1708 = 0.0;
    }
    float fa = _1708;
    c = mix(c, ubuf.fogCol, vec3(fa));
    c = mix(c, ubuf.fogCol * 1.0499999523162841796875, vec3(wisp * 0.300000011920928955078125));
    if (ubuf.rain > 0.0)
    {
        vec3 sc = ((ubuf.fogCol * 1.25) + ((((vec3(1.0, 0.63999998569488525390625, 0.319999992847442626953125) * glow) / vec3(12.80000019073486328125)) * ubuf.lightsOn) * 0.800000011920928955078125)) + vec3(0.02999999932944774627685546875);
        float r_1 = 0.0;
        vec2 param_17 = px;
        float param_18 = 5.0;
        float param_19 = 130.0;
        float param_20 = 24.0;
        float param_21 = 0.5;
        float param_22 = 520.0;
        float param_23 = 0.699999988079071044921875 * ubuf.rain;
        float param_24 = 31.0;
        float _1774 = rainStreaks(param_17, param_18, param_19, param_20, param_21, param_22, param_23, param_24);
        r_1 += ((_1774 * 0.4000000059604644775390625) * step(0.550000011920928955078125, dist));
        vec2 param_25 = px;
        float param_26 = 9.0;
        float param_27 = 230.0;
        float param_28 = 58.0;
        float param_29 = 0.699999988079071044921875;
        float param_30 = 900.0;
        float param_31 = 0.699999988079071044921875 * ubuf.rain;
        float param_32 = 7.0;
        float _1797 = rainStreaks(param_25, param_26, param_27, param_28, param_29, param_30, param_31, param_32);
        r_1 += ((_1797 * 0.5) * step(0.319999992847442626953125, dist));
        vec2 param_33 = px;
        float param_34 = 19.0;
        float param_35 = 440.0;
        float param_36 = 150.0;
        float param_37 = 1.0;
        float param_38 = 1600.0;
        float param_39 = 0.60000002384185791015625 * ubuf.rain;
        float param_40 = 3.0;
        float _1820 = rainStreaks(param_33, param_34, param_35, param_36, param_37, param_38, param_39, param_40);
        r_1 += ((_1820 * 0.4199999868869781494140625) * step(0.14000000059604644775390625, dist));
        vec2 param_41 = px;
        float param_42 = 53.0;
        float param_43 = 900.0;
        float param_44 = 380.0;
        float param_45 = 2.400000095367431640625;
        float param_46 = 2600.0;
        float param_47 = 0.449999988079071044921875 * ubuf.rain;
        float param_48 = 1.0;
        float _1844 = rainStreaks(param_41, param_42, param_43, param_44, param_45, param_46, param_47, param_48);
        r_1 += (_1844 * 0.1599999964237213134765625);
        c = mix(c, sc, vec3(clamp(r_1, 0.0, 0.800000011920928955078125)));
        vec2 q = vec2((uv.x * sa) + ((uv.y * ubuf.windX) * 0.300000011920928955078125), uv.y);
        vec2 param_49 = vec2((q.x * 4.0) + ((ubuf.time * 0.07999999821186065673828125) * ubuf.windX), (q.y * 0.699999988079071044921875) - (ubuf.time * 0.89999997615814208984375));
        float _1889 = fbm(param_49);
        float curtain = _1889;
        c = mix(c, ubuf.fogCol, vec3((ubuf.rain * pow(dist, 1.5)) * (0.119999997317790985107421875 + (0.3499999940395355224609375 * smoothstep(0.3499999940395355224609375, 0.75, curtain)))));
        if ((ground > 0.4000000059604644775390625) && (up > 0.25))
        {
            vec2 param_50 = px;
            float param_51 = near;
            float param_52 = 1.60000002384185791015625 + ubuf.rain;
            c = mix(c, sc * 1.0499999523162841796875, vec3((((splashes(param_50, param_51, param_52) * ubuf.rain) * ground) * smoothstep(0.4000000059604644775390625, 0.800000011920928955078125, up)) * 0.3499999940395355224609375));
        }
    }
    if (ubuf.snowing > 0.0)
    {
        vec3 param_53 = ubuf.fogCol;
        vec3 fc = (vec3(0.930000007152557373046875, 0.949999988079071044921875, 1.0) * max(luma(param_53) * 1.35000002384185791015625, 0.25)) + ((((vec3(1.0, 0.63999998569488525390625, 0.319999992847442626953125) * glow) / vec3(12.80000019073486328125)) * ubuf.lightsOn) * 0.5);
        float s = 0.0;
        vec2 param_54 = px;
        float param_55 = 13.0;
        float param_56 = 0.699999988079071044921875;
        float param_57 = 0.5;
        float param_58 = 26.0;
        float param_59 = 0.550000011920928955078125 * ubuf.snowing;
        float param_60 = 41.0;
        float _1973 = snowFlakes(param_54, param_55, param_56, param_57, param_58, param_59, param_60);
        s += ((_1973 * 0.449999988079071044921875) * step(0.60000002384185791015625, dist));
        vec2 param_61 = px;
        float param_62 = 24.0;
        float param_63 = 1.2000000476837158203125;
        float param_64 = 0.60000002384185791015625;
        float param_65 = 42.0;
        float param_66 = 0.550000011920928955078125 * ubuf.snowing;
        float param_67 = 23.0;
        float _1993 = snowFlakes(param_61, param_62, param_63, param_64, param_65, param_66, param_67);
        s += ((_1993 * 0.64999997615814208984375) * step(0.3499999940395355224609375, dist));
        vec2 param_68 = px;
        float param_69 = 48.0;
        float param_70 = 2.2000000476837158203125;
        float param_71 = 0.89999997615814208984375;
        float param_72 = 70.0;
        float param_73 = 0.5 * ubuf.snowing;
        float param_74 = 9.0;
        float _2014 = snowFlakes(param_68, param_69, param_70, param_71, param_72, param_73, param_74);
        s += ((_2014 * 0.800000011920928955078125) * step(0.1500000059604644775390625, dist));
        vec2 param_75 = px;
        float param_76 = 150.0;
        float param_77 = 7.0;
        float param_78 = 5.0;
        float param_79 = 120.0;
        float param_80 = 0.449999988079071044921875 * ubuf.snowing;
        float param_81 = 2.0;
        float _2033 = snowFlakes(param_75, param_76, param_77, param_78, param_79, param_80, param_81);
        s += (_2033 * 0.3499999940395355224609375);
        c = mix(c, fc, vec3(clamp(s, 0.0, 1.0)));
        c = mix(c, ubuf.fogCol, vec3((ubuf.snowing * 0.1500000059604644775390625) * pow(dist, 1.2999999523162841796875)));
    }
    vec2 vq = (uv - vec2(0.5)) * vec2(sa / 2.2000000476837158203125, 1.0);
    c *= (1.0 - (smoothstep(0.4000000059604644775390625, 1.0, length(vq)) * 0.3499999940395355224609375));
    vec2 param_82 = (uv * ubuf.resolution) + vec2(fract(ubuf.time) * 100.0);
    float _2081 = hash(param_82);
    c += vec3((_2081 - 0.5) * 0.017999999225139617919921875);
    fragColor = vec4(c, 1.0) * ubuf.qt_Opacity;
}

