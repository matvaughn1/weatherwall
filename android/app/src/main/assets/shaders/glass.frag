#version 300 es
precision highp float;
precision highp int;

struct buf
{
    mat4 qt_Matrix;
    float qt_Opacity;
    vec2 resolution;
    float time;
    float amount;
    float windX;
};

uniform buf ubuf;

uniform highp sampler2D scene;

in vec2 qt_TexCoord0;
layout(location = 0) out vec4 fragColor;

float hash(inout vec2 p)
{
    p = fract(p * vec2(443.897003173828125, 441.423004150390625));
    p += vec2(dot(p, p.yx + vec2(19.1900005340576171875)));
    return fract((p.x + p.y) * p.x);
}

float pathX(float col, float colW, float y, float h)
{
    float kink = floor(y / 70.0);
    vec2 param = vec2(kink, h);
    float _319 = hash(param);
    return (((col + 0.5) + (0.0500000007450580596923828125 * sin((y * 0.006000000052154064178466796875) + (h * 30.0)))) + (0.0500000007450580596923828125 * (_319 - 0.5))) * colW;
}

vec4 dropAt(vec2 d, float r, float wobble)
{
    float a = atan(d.y, d.x);
    float rr = r * ((1.0 + (0.070000000298023223876953125 * sin((a * 3.0) + wobble))) + (0.039999999105930328369140625 * sin((a * 5.0) + (wobble * 2.2999999523162841796875))));
    float q = 1.0 - (dot(d, d) / (rr * rr));
    vec4 _134;
    if (q > 0.0)
    {
        _134 = vec4(sqrt(q), d / vec2(rr), rr);
    }
    else
    {
        _134 = vec4(0.0);
    }
    return _134;
}

vec4 runningDrops(vec2 px, float colW, float seed, float amt, out float wiped)
{
    wiped = 0.0;
    float col = floor(px.x / colW);
    vec2 param = vec2(col, seed);
    float _338 = hash(param);
    float h = _338;
    if (h > amt)
    {
        return vec4(0.0);
    }
    float H = ubuf.resolution.y;
    vec2 param_1 = vec2(col, seed + 1.0);
    float _357 = hash(param_1);
    float period = 7.0 + (9.0 * _357);
    float t = fract((ubuf.time / period) + (h * 7.0));
    float s = t + (0.02199999988079071044921875 * sin(((t * 6.283199787139892578125) * 6.0) + (h * 9.0)));
    float y = ((s * 1.35000002384185791015625) - 0.20000000298023223876953125) * H;
    vec2 param_2 = vec2(col, seed + 2.0);
    float _398 = hash(param_2);
    float r = 5.0 + (6.5 * _398);
    float param_3 = col;
    float param_4 = colW;
    float param_5 = y;
    float param_6 = h;
    float x = pathX(param_3, param_4, param_5, param_6);
    vec2 d = px - vec2(x, y);
    d.y *= ((d.y < 0.0) ? 0.75 : 1.14999997615814208984375);
    vec2 param_7 = d;
    float param_8 = r;
    float param_9 = h * 50.0;
    vec4 drop = dropAt(param_7, param_8, param_9);
    if (drop.x > 0.0)
    {
        return drop;
    }
    float above = y - px.y;
    float fade = smoothstep(1.0, 0.89999997615814208984375, t);
    float len = H * (0.3499999940395355224609375 + (0.300000011920928955078125 * h));
    if ((above > 0.0) && (above < len))
    {
        float k = 1.0 - (above / len);
        float param_10 = col;
        float param_11 = colW;
        float param_12 = px.y;
        float param_13 = h;
        float tx = pathX(param_10, param_11, param_12, param_13);
        wiped = (smoothstep(r * 0.89999997615814208984375, r * 0.4000000059604644775390625, abs(px.x - tx)) * k) * fade;
        float seg = 13.0;
        float sid = floor(px.y / seg);
        vec2 param_14 = vec2((col * 3.099999904632568359375) + sid, seed);
        float _517 = hash(param_14);
        float sh = _517;
        if (sh > 0.3499999940395355224609375)
        {
            float param_15 = col;
            float param_16 = colW;
            float param_17 = (sid + 0.5) * seg;
            float param_18 = h;
            vec2 c2 = vec2(pathX(param_15, param_16, param_17, param_18) + (((sh - 0.60000002384185791015625) * r) * 0.800000011920928955078125), (sid + 0.5) * seg);
            vec2 param_19 = px - c2;
            float param_20 = (((1.2000000476837158203125 + (2.599999904632568359375 * sh)) * k) * fade) + 0.00999999977648258209228515625;
            float param_21 = sh * 20.0;
            vec4 dd = dropAt(param_19, param_20, param_21);
            if (dd.x > 0.0)
            {
                return dd;
            }
        }
    }
    return vec4(0.0);
}

vec4 stickyDrops(vec2 px, float cell, float rmin, float rmax, float rate, float seed, float amt)
{
    vec2 id = floor(px / vec2(cell));
    vec2 f = px - (id * cell);
    vec2 param = id + vec2(seed);
    float _170 = hash(param);
    float h = _170;
    float cyc = (ubuf.time * rate) + (h * 10.0);
    float k = floor(cyc);
    float t = fract(cyc);
    vec2 param_1 = (id + vec2(seed)) + vec2(k * 1.309999942779541015625);
    float _203 = hash(param_1);
    if (_203 > amt)
    {
        return vec4(0.0);
    }
    vec2 param_2 = (id + vec2(k * 2.099999904632568359375)) + vec2(seed);
    float _223 = hash(param_2);
    vec2 param_3 = ((id + vec2(k * 3.7000000476837158203125)) + vec2(seed)) + vec2(1.0);
    float _236 = hash(param_3);
    vec2 ctr = (vec2(0.20000000298023223876953125) + (vec2(_223, _236) * 0.60000002384185791015625)) * cell;
    vec2 param_4 = (id + vec2(k * 5.30000019073486328125)) + vec2(seed);
    float _255 = hash(param_4);
    float r = mix(rmin, rmax, pow(_255, 2.5)) * (1.0 - ((t * t) * 0.5));
    vec2 d = f - ctr;
    d.y *= 1.10000002384185791015625;
    vec2 param_5 = d;
    float param_6 = r;
    float param_7 = (h * 40.0) + k;
    vec4 drop = dropAt(param_5, param_6, param_7);
    drop.x *= smoothstep(1.0, 0.800000011920928955078125, t);
    return drop;
}

float luma3(vec3 c)
{
    return dot(c, vec3(0.2989999949932098388671875, 0.58700001239776611328125, 0.114000000059604644775390625));
}

void main()
{
    vec2 uv = qt_TexCoord0;
    vec2 px = uv * ubuf.resolution;
    vec3 base = texture(scene, uv).xyz;
    if (ubuf.amount < 0.004999999888241291046142578125)
    {
        fragColor = vec4(base, 1.0) * ubuf.qt_Opacity;
        return;
    }
    vec2 param = px;
    float param_1 = 95.0;
    float param_2 = 1.0;
    float param_3 = ubuf.amount * 0.550000011920928955078125;
    float param_4;
    vec4 _628 = runningDrops(param, param_1, param_2, param_3, param_4);
    float w1 = param_4;
    vec4 run = _628;
    vec2 param_5 = px + vec2(47.0, 0.0);
    float param_6 = 140.0;
    float param_7 = 5.0;
    float param_8 = ubuf.amount * 0.4000000059604644775390625;
    float param_9;
    vec4 _645 = runningDrops(param_5, param_6, param_7, param_8, param_9);
    float w2 = param_9;
    vec4 run2 = _645;
    float wiped = max(w1, w2);
    vec2 param_10 = px;
    float param_11 = 46.0;
    float param_12 = 3.0;
    float param_13 = 10.5;
    float param_14 = 0.039999999105930328369140625;
    float param_15 = 1.0;
    float param_16 = (ubuf.amount * 0.89999997615814208984375) * (1.0 - wiped);
    vec4 big = stickyDrops(param_10, param_11, param_12, param_13, param_14, param_15, param_16);
    vec2 param_17 = px;
    float param_18 = 17.0;
    float param_19 = 0.800000011920928955078125;
    float param_20 = 2.400000095367431640625;
    float param_21 = 0.0599999986588954925537109375;
    float param_22 = 4.0;
    float param_23 = ubuf.amount * (1.0 - wiped);
    vec4 small = stickyDrops(param_17, param_18, param_19, param_20, param_21, param_22, param_23);
    vec4 drop = run;
    if (run2.x > drop.x)
    {
        drop = run2;
    }
    if (big.x > drop.x)
    {
        drop = big;
    }
    if (small.x > drop.x)
    {
        drop = small;
    }
    vec3 col = base;
    if (drop.x > 0.0)
    {
        vec2 rel = drop.yz;
        float r = drop.w;
        vec2 off = ((-rel) * r) * (2.2000000476837158203125 + (1.5 * (1.0 - drop.x)));
        vec2 q = uv + (off / ubuf.resolution);
        vec2 b = vec2(1.2000000476837158203125) / ubuf.resolution;
        col = (((((texture(scene, q).xyz * 2.0) + texture(scene, q + vec2(b.x, 0.0)).xyz) + texture(scene, q - vec2(b.x, 0.0)).xyz) + texture(scene, q + vec2(0.0, b.y)).xyz) + texture(scene, q - vec2(0.0, b.y)).xyz) / vec3(6.0);
        col *= 1.03999996185302734375;
        float rim = smoothstep(0.550000011920928955078125, 0.0, drop.x);
        col = mix(col, col * 0.3499999940395355224609375, vec3(rim * 0.75));
        float g = smoothstep(0.319999992847442626953125, 0.0, length(rel - vec2(-0.319999992847442626953125, -0.4199999868869781494140625)));
        vec3 param_24 = base;
        col += vec3((g * g) * (0.180000007152557373046875 + (luma3(param_24) * 0.4000000059604644775390625)));
        col += vec3((smoothstep(0.25, 0.0, abs(length(rel) - 0.800000011920928955078125)) * step(0.300000011920928955078125, rel.y)) * 0.0500000007450580596923828125);
    }
    col = mix(col, vec3(dot(base, vec3(0.333000004291534423828125))), vec3(ubuf.amount * 0.039999999105930328369140625));
    fragColor = vec4(col, 1.0) * ubuf.qt_Opacity;
}

