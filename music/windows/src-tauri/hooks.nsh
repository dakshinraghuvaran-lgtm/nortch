; Toggle was called Nortch Music before. Its old install goes away, so there aren't two of them; what
; it keeps (the account, downloads) is stored under the app's id, which is still the same.
!macro NSIS_HOOK_PREINSTALL
  IfFileExists "$LOCALAPPDATA\Nortch Music\uninstall.exe" 0 no_old
    ; (_?= makes it wait until it's done. It can't delete itself then.)
    ExecWait '"$LOCALAPPDATA\Nortch Music\uninstall.exe" /S _?=$LOCALAPPDATA\Nortch Music'
    Delete "$LOCALAPPDATA\Nortch Music\uninstall.exe"
    RMDir "$LOCALAPPDATA\Nortch Music"
  no_old:
!macroend
