#import "Common/ShaderLib/GLSLCompat.glsllib"

// DK II adds a glowing sprite to the bytes of the screen. We draw in linear
// light, where the same sum of two dark colours stays far darker, so a faint
// glow like the Vampire's mist would not be seen. The sprite is added here as
// it would brighten a background of the given screen brightness. The unlit
// floor of a dungeon is about 0.2. The glows are drawn after the mist of their
// effect, where DK II draws them mixed in with it, so a little less (0.15) is
// taken. The mist of a rising Vampire then measures 105 to 150 of 255 in its
// middle, in DK II 85 to 100.

#ifdef USE_TEXTURE
uniform sampler2D m_Texture;
varying vec4 texCoord;
#endif
uniform float m_Background;

varying vec4 color;

const vec3 GAMMA = vec3(2.2);

void main(){
    if (color.a <= 0.01)
        discard;

    #ifdef USE_TEXTURE
        #ifdef POINT_SPRITE
            vec2 uv = mix(texCoord.xy, texCoord.zw, gl_PointCoord.xy);
        #else
            vec2 uv = texCoord.xy;
        #endif
        vec4 light = texture2D(m_Texture, uv) * color;
    #else
        vec4 light = color;
    #endif

    vec3 screen = pow(max(light.rgb, vec3(0.0)), 1.0 / GAMMA);
    vec3 background = vec3(m_Background);
    gl_FragColor = vec4(pow(background + screen, GAMMA) - pow(background, GAMMA), light.a);
}
