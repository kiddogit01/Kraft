// Sondeur GLX (diagnostic CI) — étape 1.
// Exécute sous Xvfb les appels exacts de PlatformGLX (Filament) et signale
// lequel échoue : glXChooseFBConfig, glXCreateContextAttribsARB, glXCreatePbuffer.
// Compilation (CI) : clang-18 tests/glx_probe.c -o glx_probe -lGL -lX11
//
// Sortie = chaque étape sur stdout ; code retour != 0 si une étape échoue.

#include <X11/Xlib.h>
#include <GL/glx.h>
#include <stdio.h>
#include <stdlib.h>

static int g_xerror = 0;

static int onError(Display* dpy, XErrorEvent* ev) {
    char text[256];
    XGetErrorText(dpy, ev->error_code, text, sizeof(text));
    printf("XERROR: %s (code=%d major=%d minor=%d serial=%lu)\n",
           text, ev->error_code, ev->request_code, ev->minor_code,
           (unsigned long) ev->serial);
    g_xerror = 1;
    return 0;
}

int main(void) {
    XSetErrorHandler(onError);

    Display* dpy = XOpenDisplay(NULL);
    if (!dpy) {
        printf("FAIL XOpenDisplay (DISPLAY=%s)\n",
               getenv("DISPLAY") ? getenv("DISPLAY") : "(null)");
        return 1;
    }

    int major = 0, minor = 0;
    if (!glXQueryVersion(dpy, &major, &minor)) {
        printf("FAIL glXQueryVersion\n");
        return 1;
    }
    printf("GLX version: %d.%d\n", major, minor);
    printf("GLX server vendor: %s\n", glXQueryServerString(dpy, DefaultScreen(dpy), GLX_VENDOR));

    int count = 0;
    int attribs[] = { GLX_DOUBLEBUFFER, True, GLX_DEPTH_SIZE, 24, None };
    GLXFBConfig* configs = glXChooseFBConfig(dpy, DefaultScreen(dpy), attribs, &count);
    XSync(dpy, False);
    printf("glXChooseFBConfig: count=%d error=%d\n", count, g_xerror);
    if (!configs || count == 0) {
        printf("FAIL glXChooseFBConfig (aucune config DOUBLEBUFFER+DEPTH24)\n");
        return 1;
    }

    GLXFBConfig cfg = configs[0];
    int drawableType = 0, caveat = 0, renderable = 0;
    glXGetFBConfigAttrib(dpy, cfg, GLX_DRAWABLE_TYPE, &drawableType);
    glXGetFBConfigAttrib(dpy, cfg, GLX_CONFIG_CAVEAT, &caveat);
    glXGetFBConfigAttrib(dpy, cfg, GLX_X_RENDERABLE, &renderable);
    printf("config[0]: drawable_type=0x%x (window=0x%x pbuffer=0x%x) caveat=0x%x x_renderable=%d\n",
           drawableType, GLX_WINDOW_BIT, GLX_PBUFFER_BIT, caveat, renderable);
    XFree(configs);

    PFNGLXCREATECONTEXTATTRIBSARBPROC createContext =
            (PFNGLXCREATECONTEXTATTRIBSARBPROC)
                    glXGetProcAddressARB((const GLubyte*) "glXCreateContextAttribsARB");
    if (!createContext) {
        printf("FAIL glXGetProcAddressARB(glXCreateContextAttribsARB) = NULL\n");
        return 1;
    }

    GLXContext ctx = NULL;
    for (int minorV = 6; minorV >= 1 && !ctx; --minorV) {
        int ctxAttribs[] = {
                GLX_CONTEXT_MAJOR_VERSION_ARB, 4,
                GLX_CONTEXT_MINOR_VERSION_ARB, minorV,
                GL_NONE
        };
        g_xerror = 0;
        ctx = createContext(dpy, cfg, NULL, True, ctxAttribs);
        XSync(dpy, False);
        printf("glXCreateContextAttribs 4.%d: ctx=%p error=%d\n",
               minorV, (void*) ctx, g_xerror);
    }
    if (!ctx) {
        printf("FAIL glXCreateContextAttribsARB (aucune version 4.x)\n");
        return 1;
    }

    int pbufferAttribs[] = { GLX_PBUFFER_WIDTH, 1, GLX_PBUFFER_HEIGHT, 1, GL_NONE };
    g_xerror = 0;
    GLXPbuffer pbuffer = glXCreatePbuffer(dpy, cfg, pbufferAttribs);
    XSync(dpy, False);
    printf("glXCreatePbuffer: pbuffer=%lu error=%d\n",
           (unsigned long) pbuffer, g_xerror);
    if (!pbuffer || g_xerror) {
        printf("FAIL glXCreatePbuffer (pbuffer indisponible sur cette config)\n");
        return 1;
    }

    if (!glXMakeCurrent(dpy, pbuffer, ctx)) {
        printf("FAIL glXMakeCurrent\n");
        return 1;
    }
    printf("GL_RENDERER: %s\n", (const char*) glGetString(GL_RENDERER));
    printf("GL_VERSION: %s\n", (const char*) glGetString(GL_VERSION));
    printf("PROBE OK\n");
    return 0;
}
