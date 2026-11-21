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
    vec3 moonDir;
    float moonPhase;
    float snowGround;
    float overcast;
    float fog;
    float mountainSnow;
};

uniform buf ubuf;

in vec2 qt_TexCoord0;
layout(location = 0) out vec4 fragColor;

vec3 rayDir(vec2 uv)
{
    float aspect = ubuf.resolution.x / ubuf.resolution.y;
    vec2 ndc = vec2(((uv.x - 0.5) * 2.0) * aspect, (0.5 - uv.y) * 2.0) * 0.577400028705596923828125;
    vec3 fwd = vec3(0.0, 0.20356716215610504150390625, 0.97906100749969482421875);
    vec3 up = vec3(0.0, 0.97906100749969482421875, -0.20356716215610504150390625);
    return normalize((fwd + (vec3(1.0, 0.0, 0.0) * ndc.x)) + (up * ndc.y));
}

float horizonY()
{
    return 0.6800491809844970703125;
}

vec2 rsi(vec3 r0, vec3 rd, float sr)
{
    float a = dot(rd, rd);
    float b = 2.0 * dot(rd, r0);
    float c = dot(r0, r0) - (sr * sr);
    float d = (b * b) - ((4.0 * a) * c);
    if (d < 0.0)
    {
        return vec2(100000.0, -100000.0);
    }
    return vec2(((-b) - sqrt(d)) / (2.0 * a), ((-b) + sqrt(d)) / (2.0 * a));
}

vec3 atmosphere(vec3 r, vec3 pSun)
{
    vec3 param = vec3(0.0, 6372000.0, 0.0);
    vec3 param_1 = r;
    float param_2 = 6471000.0;
    vec2 p = rsi(param, param_1, param_2);
    if (p.x > p.y)
    {
        return vec3(0.0);
    }
    vec3 param_3 = vec3(0.0, 6372000.0, 0.0);
    vec3 param_4 = r;
    float param_5 = 6371000.0;
    p.y = min(p.y, rsi(param_3, param_4, param_5).x);
    float iStep = (p.y - p.x) / 12.0;
    float iTime = 0.0;
    vec3 totalRlh = vec3(0.0);
    vec3 totalMie = vec3(0.0);
    float iOdRlh = 0.0;
    float iOdMie = 0.0;
    float mu = dot(r, pSun);
    float mumu = mu * mu;
    float gg = 0.5745639801025390625;
    float pRlh = 0.0596831031143665313720703125 * (1.0 + mumu);
    float pMie = (0.119366206228733062744140625 * ((1.0 - gg) * (mumu + 1.0))) / (pow((1.0 + gg) - ((2.0 * mu) * 0.75800001621246337890625), 1.5) * (2.0 + gg));
    for (int i = 0; i < 12; i++)
    {
        vec3 iPos = vec3(0.0, 6372000.0, 0.0) + (r * (iTime + (iStep * 0.5)));
        float iHeight = length(iPos) - 6371000.0;
        float odR = exp((-iHeight) / 8000.0) * iStep;
        float odM = exp((-iHeight) / 1200.0) * iStep;
        iOdRlh += odR;
        iOdMie += odM;
        vec3 param_6 = iPos;
        vec3 param_7 = pSun;
        float param_8 = 6471000.0;
        float jStep = rsi(param_6, param_7, param_8).y / 4.0;
        float jTime = 0.0;
        float jOdRlh = 0.0;
        float jOdMie = 0.0;
        for (int j = 0; j < 4; j++)
        {
            vec3 jPos = iPos + (pSun * (jTime + (jStep * 0.5)));
            float jHeight = length(jPos) - 6371000.0;
            jOdRlh += (exp((-jHeight) / 8000.0) * jStep);
            jOdMie += (exp((-jHeight) / 1200.0) * jStep);
            jTime += jStep;
        }
        vec3 attn = exp(-(vec3(2.0999999833293259143829345703125e-05 * (iOdMie + jOdMie)) + (vec3(5.5000000429572537541389465332031e-06, 1.2999999853491317480802536010742e-05, 2.2399999579647555947303771972656e-05) * (iOdRlh + jOdRlh))));
        totalRlh += (attn * odR);
        totalMie += (attn * odM);
        iTime += iStep;
    }
    return (((vec3(5.5000000429572537541389465332031e-06, 1.2999999853491317480802536010742e-05, 2.2399999579647555947303771972656e-05) * pRlh) * totalRlh) + (totalMie * (pMie * 2.0999999833293259143829345703125e-05))) * 22.0;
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
    float _153 = hash(param);
    vec2 param_1 = i + vec2(1.0, 0.0);
    float _158 = hash(param_1);
    vec2 param_2 = i + vec2(0.0, 1.0);
    float _166 = hash(param_2);
    vec2 param_3 = i + vec2(1.0);
    float _171 = hash(param_3);
    return mix(mix(_153, _158, u.x), mix(_166, _171, u.x), u.y);
}

float ridge(inout float x, float seed)
{
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++)
    {
        vec2 param = vec2(x, seed);
        float n = _noise(param);
        v += (a * (1.0 - abs((n * 2.0) - 1.0)));
        x *= 2.099999904632568359375;
        a *= 0.5;
    }
    return v;
}

float mountainTop(float ax)
{
    float mx = (ax * 0.550000011920928955078125) + 4.0;
    float param = mx;
    float param_1 = 1.89999997615814208984375;
    float _270 = ridge(param, param_1);
    vec2 param_2 = vec2(mx * 0.4000000059604644775390625, 5.0);
    return (horizonY() - 0.02999999932944774627685546875) - ((0.300000011920928955078125 * _270) * (0.60000002384185791015625 + (0.4000000059604644775390625 * _noise(param_2))));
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
    vec2 param = uv;
    vec3 d = rayDir(param);
    float hy = horizonY();
    float nightness = smoothstep(0.0199999995529651641845703125, -0.1500000059604644775390625, ubuf.sunDir.y);
    vec3 param_1 = normalize(vec3(d.x, max(d.y, 0.00200000009499490261077880859375), d.z));
    vec3 param_2 = ubuf.sunDir;
    vec3 col = vec3(1.0) - exp(-atmosphere(param_1, param_2));
    col += (vec3(0.00999999977648258209228515625, 0.014999999664723873138427734375, 0.0350000001490116119384765625) * (1.2999999523162841796875 - d.y));
    vec2 cell = floor((uv * ubuf.resolution) / vec2(3.0));
    vec2 param_3 = cell;
    float _623 = hash(param_3);
    float h = _623;
    if (h > 0.9965000152587890625)
    {
        float b = pow((h - 0.9965000152587890625) / 0.0035000001080334186553955078125, 3.0);
        col += (((vec3(0.85000002384185791015625, 0.89999997615814208984375, 1.0) * b) * nightness) * smoothstep(0.0199999995529651641845703125, 0.25, d.y));
    }
    float moonUp = smoothstep(-0.00999999977648258209228515625, 0.039999999105930328369140625, ubuf.moonDir.y);
    float cosM = dot(d, ubuf.moonDir);
    vec3 mR = normalize(cross(vec3(0.0, 1.0, 0.0), ubuf.moonDir));
    vec3 mU = cross(ubuf.moonDir, mR);
    vec2 lc = vec2(dot(d, mR), dot(d, mU)) / vec2(0.0199999995529651641845703125);
    float lit = 0.5 - (0.5 * cos((ubuf.moonPhase * 2.0) * 3.1415927410125732421875));
    bool _693 = cosM > 0.0;
    bool _699;
    if (_693)
    {
        _699 = length(lc) < 1.0;
    }
    else
    {
        _699 = _693;
    }
    if (_699)
    {
        vec3 n = vec3(lc, sqrt(1.0 - dot(lc, lc)));
        float a = (ubuf.moonPhase * 2.0) * 3.1415927410125732421875;
        vec3 L = vec3(sin(a), 0.0, -cos(a));
        float shade = max(dot(n, L), 0.0);
        vec2 param_4 = (lc * 2.5) + vec2(7.0);
        float maria = 0.7799999713897705078125 + (0.2199999988079071044921875 * _noise(param_4));
        vec3 mc = vec3(0.949999988079071044921875, 0.930000007152557373046875, 0.87000000476837158203125) * ((shade * maria) + 0.02500000037252902984619140625);
        float edge = smoothstep(1.0, 0.939999997615814208984375, length(lc));
        col = mix(col, (col * 0.300000011920928955078125) + mc, vec3((edge * moonUp) * mix(1.0, 0.3499999940395355224609375, 1.0 - nightness)));
    }
    col += ((((vec3(0.60000002384185791015625, 0.64999997615814208984375, 0.75) * pow(max(cosM, 0.0), 4000.0)) * 0.119999997317790985107421875) * lit) * moonUp);
    float cosA = dot(d, ubuf.sunDir);
    float disc = smoothstep(0.999855518341064453125, 0.9998948574066162109375, cosA);
    float sunUp = smoothstep(-0.02999999932944774627685546875, 0.00999999977648258209228515625, ubuf.sunDir.y);
    col += ((ubuf.sunCol * ((pow(max(cosA, 0.0), 2500.0) * 0.60000002384185791015625) + (pow(max(cosA, 0.0), 120.0) * 0.119999997317790985107421875))) * sunUp);
    col = mix(col, mix(ubuf.sunCol, vec3(1.0, 0.980000019073486328125, 0.920000016689300537109375), vec3(0.5)) * 1.2999999523162841796875, vec3(disc * sunUp));
    float ax = (uv.x * ubuf.resolution.x) / ubuf.resolution.y;
    float aaY = 1.5 / ubuf.resolution.y;
    float sunAmt = max(ubuf.sunDir.y, 0.0) * (1.0 - (ubuf.overcast * 0.85000002384185791015625));
    vec3 amb = (mix(ubuf.zenCol, vec3(dot(ubuf.zenCol, vec3(0.333000004291534423828125))), vec3(ubuf.overcast * 0.699999988079071044921875)) * 0.60000002384185791015625) + vec3(0.008000000379979610443115234375, 0.00999999977648258209228515625, 0.01600000075995922088623046875);
    vec3 fogCol = mix(ubuf.horCol, vec3(dot(ubuf.horCol, vec3(0.333000004291534423828125))), vec3(ubuf.overcast * 0.75));
    float mx = (ax * 0.550000011920928955078125) + 4.0;
    float param_5 = ax;
    float mTop = mountainTop(param_5);
    float param_6 = mx + 0.00999999977648258209228515625;
    float param_7 = 1.89999997615814208984375;
    float _905 = ridge(param_6, param_7);
    float param_8 = mx - 0.00999999977648258209228515625;
    float param_9 = 1.89999997615814208984375;
    float _910 = ridge(param_8, param_9);
    float slopeM = _905 - _910;
    float facing = clamp(0.550000011920928955078125 + ((slopeM * 6.0) * sign(ubuf.sunDir.x + 9.9999997473787516355514526367188e-05)), 0.1500000059604644775390625, 1.0);
    vec2 param_10 = vec2(ax * 18.0, uv.y * 30.0);
    float _938 = fbm(param_10);
    vec3 rock = vec3(0.300000011920928955078125, 0.310000002384185791015625, 0.3300000131130218505859375) * (0.75 + (0.300000011920928955078125 * _938));
    vec2 param_11 = vec2(ax * 9.0, 2.0);
    float _952 = fbm(param_11);
    float capDepth = ubuf.mountainSnow * (0.0500000007450580596923828125 + (0.0599999986588954925537109375 * _952));
    float cap = smoothstep((mTop + capDepth) + 0.006000000052154064178466796875, (mTop + capDepth) - 0.0040000001899898052215576171875, uv.y);
    vec3 mSurf = mix(rock * vec3(0.550000011920928955078125, 0.62000000476837158203125, 0.550000011920928955078125), vec3(0.920000016689300537109375, 0.939999997615814208984375, 0.9700000286102294921875), vec3(cap));
    vec3 mCol = mSurf * ((amb * 1.2000000476837158203125) + (((ubuf.sunCol * sunAmt) * facing) * 0.89999997615814208984375));
    mCol = mix(mCol, ubuf.horCol * 0.949999988079071044921875, vec3(0.2800000011920928955078125));
    mCol = mix(mCol, fogCol, vec3(clamp(ubuf.fog * 1.14999997615814208984375, 0.0, 1.0)));
    col = mix(col, mCol, vec3(smoothstep(mTop - aaY, mTop + aaY, uv.y)));
    float param_12 = (ax * 1.39999997615814208984375) + 7.0;
    float param_13 = 6.30000019073486328125;
    float _1034 = ridge(param_12, param_13);
    float fTop = (hy - 0.01200000010430812835693359375) - (0.0500000007450580596923828125 * _1034);
    vec2 param_14 = vec2(ax * 260.0, uv.y * 90.0);
    float trees = 0.75 + (0.5 * _noise(param_14));
    vec3 forest = mix(vec3(0.0500000007450580596923828125, 0.100000001490116119384765625, 0.070000000298023223876953125) * trees, vec3(0.85000002384185791015625, 0.87999999523162841796875, 0.920000016689300537109375), vec3((ubuf.mountainSnow * 0.550000011920928955078125) * trees));
    vec3 fCol = forest * ((amb * 1.2999999523162841796875) + ((ubuf.sunCol * sunAmt) * 0.60000002384185791015625));
    fCol = mix(fCol, ubuf.horCol * 0.85000002384185791015625, vec3(0.25));
    fCol = mix(fCol, fogCol, vec3(clamp(ubuf.fog * 0.949999988079071044921875, 0.0, 1.0)));
    col = mix(col, fCol, vec3(smoothstep(fTop - aaY, fTop + aaY, uv.y)));
    fragColor = vec4(col, 1.0) * ubuf.qt_Opacity;
}

