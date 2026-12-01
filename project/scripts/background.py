"""Runs a process where the person at the computer cannot see it.

Windows only. A Windows session can hold several *desktops*, of which exactly
one is shown and receives input. A process started on another desktop works
normally, but:

  * its windows are never drawn on screen and never take focus,
  * it receives no keyboard or mouse input from the real devices.

What a separate desktop does NOT do is protect the mouse pointer. There is one
pointer for the whole session, and a program on a hidden desktop can still
move it. This was seen directly: self-tests run while the computer was on the
lock screen (itself a separate desktop) moved the pointer on the lock screen.
So a background run needs a second measure, which is the mod's own: with
"Move the real pointer" off, the mod never asks the operating system to move
the pointer and only tells the game where the cursor is. The matrix runner
turns that off for background runs.

Those lock-screen runs are also how it is known that the game renders, ticks
and accepts the mod's cursor moves without the operating system echoing them
back, which is the situation on a hidden desktop.

Children inherit the desktop of the process that starts them, so starting
Gradle here puts the game it launches here too, provided Gradle does not hand
the build to a daemon that is already running somewhere else. Callers must
pass --no-daemon for that reason.
"""
import ctypes
import msvcrt
import os
import subprocess
from ctypes import wintypes

if os.name != "nt":
    raise ImportError("background desktops exist on Windows only")

user32 = ctypes.WinDLL("user32", use_last_error=True)
kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)

GENERIC_ALL = 0x10000000
STARTF_USESTDHANDLES = 0x00000100
HANDLE_FLAG_INHERIT = 0x00000001
WAIT_OBJECT_0 = 0x00000000
WAIT_TIMEOUT = 0x00000102


class STARTUPINFOW(ctypes.Structure):
    _fields_ = [
        ("cb", wintypes.DWORD),
        ("lpReserved", wintypes.LPWSTR),
        ("lpDesktop", wintypes.LPWSTR),
        ("lpTitle", wintypes.LPWSTR),
        ("dwX", wintypes.DWORD),
        ("dwY", wintypes.DWORD),
        ("dwXSize", wintypes.DWORD),
        ("dwYSize", wintypes.DWORD),
        ("dwXCountChars", wintypes.DWORD),
        ("dwYCountChars", wintypes.DWORD),
        ("dwFillAttribute", wintypes.DWORD),
        ("dwFlags", wintypes.DWORD),
        ("wShowWindow", wintypes.WORD),
        ("cbReserved2", wintypes.WORD),
        ("lpReserved2", ctypes.POINTER(ctypes.c_byte)),
        ("hStdInput", wintypes.HANDLE),
        ("hStdOutput", wintypes.HANDLE),
        ("hStdError", wintypes.HANDLE),
    ]


class PROCESS_INFORMATION(ctypes.Structure):
    _fields_ = [
        ("hProcess", wintypes.HANDLE),
        ("hThread", wintypes.HANDLE),
        ("dwProcessId", wintypes.DWORD),
        ("dwThreadId", wintypes.DWORD),
    ]


user32.CreateDesktopW.restype = wintypes.HANDLE
user32.CreateDesktopW.argtypes = [wintypes.LPCWSTR, wintypes.LPCWSTR, ctypes.c_void_p, wintypes.DWORD,
                                  wintypes.DWORD, ctypes.c_void_p]
user32.CloseDesktop.argtypes = [wintypes.HANDLE]
kernel32.CreateProcessW.argtypes = [wintypes.LPCWSTR, wintypes.LPWSTR, ctypes.c_void_p, ctypes.c_void_p,
                                    wintypes.BOOL, wintypes.DWORD, ctypes.c_void_p, wintypes.LPCWSTR,
                                    ctypes.POINTER(STARTUPINFOW), ctypes.POINTER(PROCESS_INFORMATION)]
kernel32.CreateProcessW.restype = wintypes.BOOL
kernel32.SetHandleInformation.argtypes = [wintypes.HANDLE, wintypes.DWORD, wintypes.DWORD]
kernel32.WaitForSingleObject.argtypes = [wintypes.HANDLE, wintypes.DWORD]
kernel32.WaitForSingleObject.restype = wintypes.DWORD
kernel32.GetExitCodeProcess.argtypes = [wintypes.HANDLE, ctypes.POINTER(wintypes.DWORD)]
kernel32.TerminateProcess.argtypes = [wintypes.HANDLE, wintypes.UINT]
kernel32.CloseHandle.argtypes = [wintypes.HANDLE]


class Desktop:
    """A private desktop, created on entry and removed on exit once nothing runs on it."""

    def __init__(self, name="XelAutoTotemTests"):
        self.name = name
        self.handle = None

    def __enter__(self):
        self.handle = user32.CreateDesktopW(self.name, None, None, 0, GENERIC_ALL, None)
        if not self.handle:
            raise ctypes.WinError(ctypes.get_last_error())
        return self

    def __exit__(self, *exc):
        if self.handle:
            user32.CloseDesktop(self.handle)
            self.handle = None

    def start(self, args, cwd, output):
        """Starts a command on this desktop with stdout and stderr going to an open binary file."""
        return Process(args, cwd, output, self.name)


class Process:
    """Just enough of subprocess.Popen for the matrix runner: wait with a timeout, and kill."""

    def __init__(self, args, cwd, output, desktop):
        self._null = open(os.devnull, "rb")
        out_handle = msvcrt.get_osfhandle(output.fileno())
        in_handle = msvcrt.get_osfhandle(self._null.fileno())
        for handle in (out_handle, in_handle):
            kernel32.SetHandleInformation(handle, HANDLE_FLAG_INHERIT, HANDLE_FLAG_INHERIT)

        startup = STARTUPINFOW()
        startup.cb = ctypes.sizeof(STARTUPINFOW)
        startup.lpDesktop = "WinSta0\\" + desktop
        startup.dwFlags = STARTF_USESTDHANDLES
        startup.hStdInput = in_handle
        startup.hStdOutput = out_handle
        startup.hStdError = out_handle

        # Batch files are run by the command interpreter.
        command = subprocess.list2cmdline(args)
        if str(args[0]).lower().endswith((".bat", ".cmd")):
            command = 'cmd.exe /d /s /c "' + command + '"'
        buffer = ctypes.create_unicode_buffer(command)

        info = PROCESS_INFORMATION()
        if not kernel32.CreateProcessW(None, buffer, None, None, True, 0, None, str(cwd),
                                       ctypes.byref(startup), ctypes.byref(info)):
            raise ctypes.WinError(ctypes.get_last_error())
        kernel32.CloseHandle(info.hThread)
        self._handle = info.hProcess
        self.pid = info.dwProcessId

    def wait(self, timeout=None):
        millis = 0xFFFFFFFF if timeout is None else int(timeout * 1000)
        if kernel32.WaitForSingleObject(self._handle, millis) == WAIT_TIMEOUT:
            raise subprocess.TimeoutExpired("background process", timeout)
        code = wintypes.DWORD()
        kernel32.GetExitCodeProcess(self._handle, ctypes.byref(code))
        return code.value

    def kill(self):
        kernel32.TerminateProcess(self._handle, 1)

    def close(self):
        if self._handle:
            kernel32.CloseHandle(self._handle)
            self._handle = None
        self._null.close()
