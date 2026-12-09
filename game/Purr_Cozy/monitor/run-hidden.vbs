' 背景執行 Run-Monitor.cmd（不顯示視窗）。由「Install-Monitor.cmd」建立的開機排程呼叫。
Set sh = CreateObject("WScript.Shell")
dir = CreateObject("Scripting.FileSystemObject").GetParentFolderName(WScript.ScriptFullName)
sh.CurrentDirectory = dir
sh.Run "cmd /c """ & dir & "\Run-Monitor.cmd"" --quiet-start", 0, False
