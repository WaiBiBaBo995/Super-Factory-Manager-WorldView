#version 330
in vec2 uv;
in vec4 tint;
out vec4 fragColor;

float segment(vec2 p,vec2 a,vec2 b) {
    vec2 d=b-a;
    return length(p-a-d*clamp(dot(p-a,d)/dot(d,d),0.0,1.0));
}
float box(vec2 p,vec2 halfSize) {
    vec2 q=abs(p)-halfSize;
    return length(max(q,0.0))+min(max(q.x,q.y),0.0);
}
float symbol(int kind,vec2 p) {
    if(kind==1) { // parcel and lid
        float body=abs(box(p,vec2(.49,.38)))-.07;
        return min(body,segment(p,vec2(-.49,-.12),vec2(.49,-.12))-.07);
    }
    if(kind==2) { // droplet
        return min(length(p-vec2(0,.18))-.36,max(abs(p.x)-(.29+.48*p.y),max(-p.y-.60,p.y-.18)));
    }
    if(kind==3) { // flask
        float neck=box(p-vec2(0,-.26),vec2(.13,.31));
        return min(neck,max(abs(p.x)-(.28+.47*p.y),max(-.1-p.y,p.y-.46)));
    }
    if(kind==4) { // lightning
        const vec2 bolt[6] = vec2[6](vec2(.38,-.75), vec2(-.48,.13), vec2(-.06,.13),
                                      vec2(-.36,.75), vec2(.49,-.18), vec2(.06,-.18));
        float edge=2.0;
        bool inside=false;
        for(int i=0;i<6;++i) {
            vec2 a=bolt[i], b=bolt[(i+1)%6];
            edge=min(edge,segment(p,a,b));
            if((a.y>p.y)!=(b.y>p.y) && p.x<(b.x-a.x)*(p.y-a.y)/(b.y-a.y)+a.x)
                inside=!inside;
        }
        return inside ? -edge : edge;
    }
    if(kind==5) { // redstone circuit
        return min(box(p,vec2(.37,.075)),min(length(p-vec2(-.37,0)),length(p-vec2(.37,0)))-.17);
    }
    if(kind==6)return min(length(p-vec2(-.23,.14))-.24,min(length(p-vec2(.2,-.18))-.21,length(p-vec2(-.23,-.36))-.12));
    if(kind==7)return abs(p.x)+abs(p.y)*.73-.4;
    if(kind==8)return min(length(p-vec2(-.25,.15))-.24,min(length(p-vec2(.25,.15))-.24,length(p-vec2(0,-.23))-.24));
    if(kind==9)return max(abs(p.x)-.49,min(abs(p.y-.17*sin(5.0*p.x)-.19),abs(p.y-.17*sin(5.0*p.x)+.19))-.07);
    return abs(length(p)-.32)-.09;
}
void main() {
    int kind=int(floor(uv.x*.5));
    vec2 q=vec2(uv.x-float(kind)*2.0,uv.y);
    if(kind==0) {
        vec2 edge=min(q,1.0-q)/max(fwidth(q),vec2(.00001));
        float coverage=smoothstep(0.0,1.35,min(edge.x,edge.y));
        fragColor=vec4(tint.rgb,tint.a*coverage);
    } else {
        vec2 p=q*2.0-1.0;
        float outer=box(p,vec2(.82))-.12;
        float aa=max(fwidth(outer),.012);
        float opacity=1.0-smoothstep(-aa,aa,outer);
        float rim=smoothstep(-.14-aa,-.14+aa,outer);
        float ink=symbol(kind,p);
        float amount=1.0-smoothstep(-max(fwidth(ink),.01)*.65,max(fwidth(ink),.01)*.65,ink);
        vec3 base=mix(tint.rgb,tint.rgb*.45,rim);
        fragColor=vec4(mix(base,vec3(1.0),amount),opacity*tint.a);
    }
}
