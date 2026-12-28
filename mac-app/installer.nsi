Unicode true
!include MUI2.nsh
!include FileFunc.nsh
!include LogicLib.nsh
!define N "SaSri Flow ${V}"
Name "${N}"
OutFile "dist\SaSri-Flow-${V}-Windows-x64-Setup.exe"
InstallDir "$LOCALAPPDATA\Programs\${N}"
RequestExecutionLevel user
SetCompressor /SOLID lzma
!define MUI_ICON "icon.ico"
!define MUI_UNICON "icon.ico"
!define MUI_FINISHPAGE_RUN "$INSTDIR\${N}.exe"
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"
!define U "Software\Microsoft\Windows\CurrentVersion\Uninstall\SaSriFlow202"
Section
  ; Remove the version this one replaces. Downloads, lists and settings are kept.
  ReadRegStr $0 HKCU "${U}" "UninstallString"
  ReadRegStr $1 HKCU "${U}" "DisplayIcon"
  ${If} $0 != ""
    ${GetParent} $1 $2
    ExecWait '$0 /S _?=$2'
    Delete "$2\Uninstall.exe"
    RMDir "$2"
  ${EndIf}
  SetOutPath "$INSTDIR"
  File /r "out\${N}-win32-x64\*"
  WriteUninstaller "$INSTDIR\Uninstall.exe"
  CreateShortcut "$SMPROGRAMS\${N}.lnk" "$INSTDIR\${N}.exe"
  CreateShortcut "$DESKTOP\${N}.lnk" "$INSTDIR\${N}.exe"
  WriteRegStr HKCU "${U}" "DisplayName" "${N}"
  WriteRegStr HKCU "${U}" "DisplayVersion" "${V}"
  WriteRegStr HKCU "${U}" "Publisher" "SaSri"
  WriteRegStr HKCU "${U}" "DisplayIcon" "$INSTDIR\${N}.exe"
  WriteRegStr HKCU "${U}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
SectionEnd
Section Uninstall
  Delete "$SMPROGRAMS\${N}.lnk"
  Delete "$DESKTOP\${N}.lnk"
  Delete "$INSTDIR\${N}.exe"
  RMDir /r "$INSTDIR\resources"
  RMDir /r "$INSTDIR\locales"
  Delete "$INSTDIR\*.dll"
  Delete "$INSTDIR\*.pak"
  Delete "$INSTDIR\*.bin"
  Delete "$INSTDIR\*.dat"
  Delete "$INSTDIR\vk_swiftshader_icd.json"
  Delete "$INSTDIR\LICENSE"
  Delete "$INSTDIR\LICENSES.chromium.html"
  Delete "$INSTDIR\version"
  Delete "$INSTDIR\Uninstall.exe"
  RMDir "$INSTDIR"
  DeleteRegKey HKCU "${U}"
SectionEnd
