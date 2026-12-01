#include <cstddef>
#include <cstdint>
#include <cstring>
#include <cstdlib>
#include <cstdio>
#include <cerrno>
#include <cstdarg>
#include <unistd.h>
#include <sys/types.h>
//
// Created by Milk on 4/25/21.
//

#ifndef BLACKBOX_BINDERHOOK_H
#define BLACKBOX_BINDERHOOK_H


#include "BaseHook.h"

class BinderHook : public BaseHook{
public:
    static void init(JNIEnv *env);
};

#endif //BLACKBOX_BINDERHOOK_H
