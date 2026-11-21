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
    vec2 windOffset;
    float coverage;
    float darkness;
    float time;
    float fog;
    float flash;
    float cityGlow;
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
    float _145 = hash(param);
    vec2 param_1 = i + vec2(1.0, 0.0);
    float _150 = hash(param_1);
    vec2 param_2 = i + vec2(0.0, 1.0);
    float _158 = hash(param_2);
    vec2 param_3 = i + vec2(1.0);
    float _163 = hash(param_3);
    return mix(mix(_145, _150, u.x), mix(_158, _163, u.x), u.y);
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

float density(vec2 p)
{
    vec2 param = (p * 0.449999988079071044921875) + vec2(ubuf.time * 0.0040000001899898052215576171875, (-ubuf.time) * 0.0030000000260770320892333984375);
    float _295 = fbm(param);
    float w = _295;
    vec2 param_1 = (p + vec2(w * 1.39999997615814208984375)) + vec2((-ubuf.time) * 0.00200000009499490261077880859375, 0.0);
    float _311 = fbm(param_1);
    float n = _311;
    float th = mix(0.800000011920928955078125, 0.100000001490116119384765625, ubuf.coverage);
    return smoothstep(th, th + 0.300000011920928955078125, n);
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
    float _262 = ridge(param, param_1);
    vec2 param_2 = vec2(mx * 0.4000000059604644775390625, 5.0);
    return (horizonY() - 0.02999999932944774627685546875) - ((0.300000011920928955078125 * _262) * (0.60000002384185791015625 + (0.4000000059604644775390625 * _noise(param_2))));
}

void main()
{
    vec2 uv = qt_TexCoord0;
    vec2 param = uv;
    vec3 d = rayDir(param);
    float hy = horizonY();
    vec3 col = vec3(0.0);
    float a = 0.0;
    vec3 hazeCol = mix(ubuf.horCol, vec3(dot(ubuf.horCol, vec3(0.333000004291534423828125))), vec3(ubuf.coverage * 0.75));
    if (d.y > 0.0)
    {
        float t = 1.0 / d.y;
        vec2 p = ((d.xz * t) * 0.800000011920928955078125) + ubuf.windOffset;
        vec2 param_1 = p;
        float dens = density(param_1);
        vec2 toSun = normalize(ubuf.sunDir.xz + vec2(9.9999997473787516355514526367188e-05)) * 0.1599999964237213134765625;
        vec2 param_2 = p + toSun;
        float shadow = density(param_2);
        float lightAmt = clamp(1.10000002384185791015625 - (shadow * 0.949999988079071044921875), 0.0, 1.0);
        float sunUp = smoothstep(-0.07999999821186065673828125, 0.0500000007450580596923828125, ubuf.sunDir.y) * (1.0 - (ubuf.coverage * 0.550000011920928955078125));
        vec3 amb = (mix(ubuf.zenCol, ubuf.horCol, vec3(0.3499999940395355224609375)) * 0.949999988079071044921875) + vec3(0.0199999995529651641845703125, 0.026000000536441802978515625, 0.04500000178813934326171875);
        amb = mix(amb, vec3(dot(amb, vec3(0.333000004291534423828125))), vec3(ubuf.coverage * 0.800000011920928955078125));
        amb += (vec3(0.07500000298023223876953125, 0.061999998986721038818359375, 0.0579999983310699462890625) * ubuf.cityGlow);
        vec3 c = amb * (1.2000000476837158203125 - (dens * 0.5));
        c += (((ubuf.sunCol * lightAmt) * sunUp) * (0.89999997615814208984375 - (dens * 0.3499999940395355224609375)));
        float cosA = max(dot(d, ubuf.sunDir), 0.0);
        c += ((((ubuf.sunCol * sunUp) * pow(cosA, 10.0)) * (1.0 - dens)) * 1.7999999523162841796875);
        c *= (1.0 - ((ubuf.darkness * 0.60000002384185791015625) * smoothstep(0.1500000059604644775390625, 1.0, dens)));
        c += ((vec3(0.800000011920928955078125, 0.85000002384185791015625, 1.0) * ubuf.flash) * (0.300000011920928955078125 + dens));
        float haze = 1.0 - exp((-t) * 0.0500000007450580596923828125);
        c = mix(c, hazeCol, vec3(haze * 0.89999997615814208984375));
        col = c;
        a = clamp((dens * smoothstep(0.0, 0.0500000007450580596923828125, d.y)) + ((haze * ubuf.coverage) * ubuf.coverage), 0.0, 1.0);
    }
    float param_3 = (uv.x * ubuf.resolution.x) / ubuf.resolution.y;
    float param_4 = (uv.x * ubuf.resolution.x) / ubuf.resolution.y;
    float behind = smoothstep(mountainTop(param_3) - 0.00200000009499490261077880859375, mountainTop(param_4) + 0.00200000009499490261077880859375, uv.y);
    a *= (1.0 - behind);
    col *= (1.0 - behind);
    float f = ubuf.fog * clamp(0.300000011920928955078125 + (0.699999988079071044921875 * smoothstep(0.1500000059604644775390625, hy + 0.07999999821186065673828125, uv.y)), 0.0, 1.0);
    vec3 fc = (mix(hazeCol, vec3(dot(hazeCol, vec3(0.333000004291534423828125))), vec3(0.5)) * 1.0499999523162841796875) + ((vec3(0.800000011920928955078125) * ubuf.flash) * 0.300000011920928955078125);
    vec3 pm = ((col * a) * (1.0 - f)) + (fc * f);
    a = (a * (1.0 - f)) + f;
    fragColor = vec4(pm, a) * ubuf.qt_Opacity;
}

