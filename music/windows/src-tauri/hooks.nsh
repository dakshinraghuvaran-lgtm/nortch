; three4 was called Nortch Music at first, and Toggle after that. An old install goes away, so there
; aren't two of them; what it keeps (the account, downloads) is stored under the app's id, which is
; still the same.
!macro REMOVE_OLD NAME
  ; (It started with Windows: this one does too.)
  ReadRegStr $0 HKCU "Software\Microsoft\Windows\CurrentVersion\Run" "${NAME}"
  StrCmp $0 "" +3
    WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Run" "${PRODUCTNAME}" "$INSTDIR\${MAINBINARYNAME}.exe --autostart"
    DeleteRegValue HKCU "Software\Microsoft\Windows\CurrentVersion\Run" "${NAME}"
  IfFileExists "$LOCALAPPDATA\${NAME}\uninstall.exe" 0 +5
    ; (It may still be running next to the clock. And _?= makes it wait until it's done; it can't delete itself then.)
    ExecWait '"$LOCALAPPDATA\${NAME}\uninstall.exe" /S _?=$LOCALAPPDATA\${NAME}'
    Delete "$LOCALAPPDATA\${NAME}\uninstall.exe"
    RMDir "$LOCALAPPDATA\${NAME}"
    Nop
!macroend
!macro NSIS_HOOK_PREINSTALL
  !insertmacro REMOVE_OLD "Nortch Music"
  !insertmacro REMOVE_OLD "Toggle"
!macroend
