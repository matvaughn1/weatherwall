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
    float time;
    float lightsOn;
    float windAmt;
    float snowGround;
    float wet;
    vec3 pal1;
    vec3 pal2;
    vec3 pal3;
    float railing;
    float multi;
};

uniform buf ubuf;

in vec2 qt_TexCoord0;
layout(location = 0) out vec4 fragColor;
float SPAN;
float BULB;

float hash(inout vec2 p)
{
    p = fract(p * vec2(443.897003173828125, 441.423004150390625));
    p += vec2(dot(p, p.yx + vec2(19.1900005340576171875)));
    return fract((p.x + p.y) * p.x);
}

float sagOf(float i)
{
    vec2 param = vec2(i, 3.099999904632568359375);
    float _156 = hash(param);
    return 0.085000000894069671630859375 + (0.0350000001490116119384765625 * _156);
}

float strandY(float ax, float i)
{
    float x0 = i * SPAN;
    float m = clamp((ax - x0) / SPAN, 0.0, 1.0);
    vec2 param = vec2(i, 9.0);
    float _190 = hash(param);
    float sway = (sin((ubuf.time * (0.5 + (0.20000000298023223876953125 * _190))) + (i * 1.7000000476837158203125)) * 0.01200000010430812835693359375) * (0.300000011920928955078125 + ubuf.windAmt);
    float param_1 = i;
    return (-0.0040000001899898052215576171875) + ((((sagOf(param_1) + sway) * 4.0) * m) * (1.0 - m));
}

float _noise(vec2 p)
{
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = (f * f) * (vec2(3.0) - (f * 2.0));
    vec2 param = i;
    float _78 = hash(param);
    vec2 param_1 = i + vec2(1.0, 0.0);
    float _85 = hash(param_1);
    vec2 param_2 = i + vec2(0.0, 1.0);
    float _93 = hash(param_2);
    vec2 param_3 = i + vec2(1.0);
    float _98 = hash(param_3);
    return mix(mix(_78, _85, u.x), mix(_93, _98, u.x), u.y);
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

void main()
{
    vec2 uv = qt_TexCoord0;
    float aspect = ubuf.resolution.x / ubuf.resolution.y;
    float ax = uv.x * aspect;
    float px = 1.0 / ubuf.resolution.y;
    vec3 col = vec3(0.0);
    float alpha = 0.0;
    vec3 glow = vec3(0.0);
    float sunAmt = max(ubuf.sunDir.y, 0.0);
    vec3 dayLight = ((ubuf.zenCol * 0.550000011920928955078125) + ((ubuf.sunCol * sunAmt) * 0.25)) + vec3(0.008000000379979610443115234375, 0.0089999996125698089599609375, 0.01200000010430812835693359375);
    SPAN = aspect / max(1.0, floor((aspect / 0.949999988079071044921875) + 0.5));
    BULB = SPAN / floor((SPAN / 0.0579999983310699462890625) + 0.5);
    float i = floor(ax / SPAN);
    float param = ax;
    float param_1 = i;
    float yc = strandY(param, param_1);
    float x0 = i * SPAN;
    float wire = smoothstep(1.60000002384185791015625 * px, 0.4000000059604644775390625 * px, abs(uv.y - yc));
    col = mix(col, vec3(0.0199999995529651641845703125), vec3(wire));
    alpha = max(alpha, wire);
    glow += (((vec3(1.0, 0.60000002384185791015625, 0.2599999904632568359375) * ubuf.lightsOn) * 0.100000001490116119384765625) * exp((-abs((uv.y - yc) - 0.014999999664723873138427734375)) * 14.0));
    float k = floor((ax - x0) / BULB);
    vec3 _422;
    vec3 _431;
    vec3 _458;
    vec3 _466;
    vec3 _475;
    for (int j = -1; j <= 1; j++)
    {
        float bk = k + float(j);
        float bx = x0 + ((bk + 0.5) * BULB);
        bool _376 = bx < x0;
        bool _385;
        if (!_376)
        {
            _385 = bx > (x0 + SPAN);
        }
        else
        {
            _385 = _376;
        }
        if (_385)
        {
            continue;
        }
        float param_2 = bx;
        float param_3 = i;
        float by = strandY(param_2, param_3) + 0.01600000075995922088623046875;
        vec2 dv = vec2(ax - bx, uv.y - by);
        vec2 param_4 = vec2(bk, i);
        float _413 = hash(param_4);
        float var = 0.85000002384185791015625 + (0.1500000059604644775390625 * _413);
        float pm = mod(bk, 3.0);
        if (pm < 1.0)
        {
            _422 = ubuf.pal1;
        }
        else
        {
            if (pm < 2.0)
            {
                _431 = ubuf.pal2;
            }
            else
            {
                _431 = ubuf.pal3;
            }
            _422 = _431;
        }
        vec3 bc = _422;
        if (ubuf.multi > 0.5)
        {
            float pm5 = mod(bk + (i * 2.0), 5.0);
            if (pm5 < 1.0)
            {
                _458 = vec3(1.0, 0.100000001490116119384765625, 0.07999999821186065673828125);
            }
            else
            {
                if (pm5 < 2.0)
                {
                    _466 = vec3(0.119999997317790985107421875, 0.89999997615814208984375, 0.25);
                }
                else
                {
                    if (pm5 < 3.0)
                    {
                        _475 = vec3(0.180000007152557373046875, 0.3499999940395355224609375, 1.0);
                    }
                    else
                    {
                        bvec3 _489 = bvec3(pm5 < 4.0);
                        _475 = vec3(_489.x ? vec3(1.0, 0.5, 0.0599999986588954925537109375).x : vec3(0.64999997615814208984375, 0.20000000298023223876953125, 1.0).x, _489.y ? vec3(1.0, 0.5, 0.0599999986588954925537109375).y : vec3(0.64999997615814208984375, 0.20000000298023223876953125, 1.0).y, _489.z ? vec3(1.0, 0.5, 0.0599999986588954925537109375).z : vec3(0.64999997615814208984375, 0.20000000298023223876953125, 1.0).z);
                    }
                    _466 = _475;
                }
                _458 = _466;
            }
            bc = _458;
        }
        float sock = (step(abs(dv.x), 0.00319999991916120052337646484375) * step(by - 0.01400000043213367462158203125, uv.y)) * step(uv.y, by - 0.006000000052154064178466796875);
        col = mix(col, vec3(0.014999999664723873138427734375), vec3(sock));
        alpha = max(alpha, sock);
        float e = length(dv / vec2(0.0062000001780688762664794921875, 0.00850000046193599700927734375));
        float glass = smoothstep(1.0, 0.800000011920928955078125, e);
        vec3 bulbOn = (mix(bc, mix(bc, vec3(1.0), vec3(0.60000002384185791015625)), vec3(smoothstep(0.89999997615814208984375, 0.20000000298023223876953125, e))) * 1.25) * var;
        vec3 bulbOff = ((vec3(0.550000011920928955078125, 0.5, 0.4199999868869781494140625) * dayLight) * 1.39999997615814208984375) + vec3(0.02999999932944774627685546875);
        col = mix(col, mix(bulbOff, bulbOn, vec3(ubuf.lightsOn)), vec3(glass));
        alpha = max(alpha, glass);
        float d2 = dot(dv, dv);
        glow += (((bc * var) * ubuf.lightsOn) * ((exp((-d2) / 0.00022000000171829015016555786132812) * 0.550000011920928955078125) + (exp((-sqrt(d2)) / 0.0350000001490116119384765625) * 0.100000001490116119384765625)));
    }
    float eave = smoothstep(0.02199999988079071044921875 + px, 0.02199999988079071044921875 - px, uv.y);
    vec3 eaveCol = ((vec3(0.1599999964237213134765625, 0.10999999940395355224609375, 0.07500000298023223876953125) * dayLight) * 0.60000002384185791015625) + (((vec3(1.0, 0.60000002384185791015625, 0.2599999904632568359375) * ubuf.lightsOn) * 0.119999997317790985107421875) * smoothstep(0.0, 0.02199999988079071044921875, uv.y));
    eave *= ubuf.railing;
    col = mix(col, eaveCol, vec3(eave));
    alpha = max(alpha, eave);
    vec2 param_5 = vec2(ax * 3.0, uv.y * 220.0);
    float _647 = fbm(param_5);
    float grain = 0.819999992847442626953125 + (0.300000011920928955078125 * _647);
    vec3 wood = vec3(0.36000001430511474609375, 0.2199999988079071044921875, 0.12999999523162841796875) * grain;
    float fall = 1.0 - (smoothstep(0.87999999523162841796875, 1.0, uv.y) * 0.550000011920928955078125);
    vec3 warmLight = ((vec3(1.0, 0.60000002384185791015625, 0.2599999904632568359375) * ubuf.lightsOn) * 0.75) * fall;
    vec3 lit = dayLight + warmLight;
    float topRail = step(0.8849999904632568359375, uv.y) * step(uv.y, 0.9049999713897705078125);
    float lowRail = step(0.97500002384185791015625, uv.y) * step(uv.y, 0.986000001430511474609375);
    float postX = fract((ax / 0.85000002384185791015625) + 0.37000000476837158203125);
    float post = step(0.87300002574920654296875, uv.y) * step(abs(postX - 0.5) * 0.85000002384185791015625, 0.017999999225139617919921875);
    float bal = (step(0.9049999713897705078125, uv.y) * step(uv.y, 0.97500002384185791015625)) * step(abs(fract(ax / 0.0419999994337558746337890625) - 0.5) * 0.0419999994337558746337890625, 0.00449999980628490447998046875);
    float deck = step(0.986000001430511474609375, uv.y);
    float solid = max(max(topRail, lowRail), max(max(post, bal), deck)) * ubuf.railing;
    vec3 woodCol = wood * lit;
    float edge = smoothstep(0.888999998569488525390625, 0.8849999904632568359375, uv.y) * topRail;
    woodCol += ((((vec3(1.0, 0.60000002384185791015625, 0.2599999904632568359375) * ubuf.lightsOn) * (0.3499999940395355224609375 + (ubuf.wet * 0.60000002384185791015625))) + (dayLight * 0.4000000059604644775390625)) * edge);
    float snowCap = (step(0.8849999904632568359375 - (0.01200000010430812835693359375 * ubuf.snowGround), uv.y) * step(uv.y, 0.887000024318695068359375)) * step(0.00999999977648258209228515625, ubuf.snowGround);
    woodCol = mix(woodCol, vec3(0.85000002384185791015625, 0.87999999523162841796875, 0.920000016689300537109375) * ((dayLight * 1.39999997615814208984375) + (warmLight * 0.800000011920928955078125)), vec3(snowCap));
    woodCol *= (1.0 - ((post * 0.1500000059604644775390625) * step(postX, 0.5)));
    woodCol *= (1.0 - ((deck * 0.3499999940395355224609375) * step(0.89999997615814208984375, fract(ax * 9.0))));
    col = mix(col, woodCol, vec3(solid));
    alpha = max(alpha, solid);
    vec2 vq = (uv - vec2(0.5)) * vec2(aspect / 2.2000000476837158203125, 1.0);
    float vig = (smoothstep(0.3499999940395355224609375, 0.949999988079071044921875, length(vq)) * 0.449999988079071044921875) * ubuf.railing;
    vec3 outc = ((col * alpha) * (1.0 - vig)) + glow;
    float outa = alpha + ((1.0 - alpha) * vig);
    fragColor = vec4(outc, outa) * ubuf.qt_Opacity;
}

