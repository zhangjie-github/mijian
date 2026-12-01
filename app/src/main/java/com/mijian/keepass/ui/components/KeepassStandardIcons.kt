package com.mijian.keepass.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AllInbox
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Scanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * KeePass 标准图标（PwIcon 0..68）到 Material 图标的映射。
 * 顺序与 KeePass 2.x 的 PwIcon 枚举保持一致。
 */
private val keepassStandardIcons: List<ImageVector> by lazy {
    listOf(
        Icons.Rounded.Key,              // 0 Key
        Icons.Rounded.Public,           // 1 World
        Icons.Rounded.Warning,          // 2 Warning
        Icons.Rounded.Dns,              // 3 NetworkServer
        Icons.Rounded.CreateNewFolder,  // 4 MarkedDirectory
        Icons.Rounded.Forum,            // 5 UserCommunication
        Icons.Rounded.Extension,        // 6 Parts
        Icons.Rounded.EventNote,        // 7 Notepad
        Icons.Rounded.TravelExplore,    // 8 WorldSocket
        Icons.Rounded.Badge,            // 9 Identity
        Icons.Rounded.Description,      // 10 PaperReady
        Icons.Rounded.PhotoCamera,      // 11 Digicam
        Icons.Rounded.WifiTethering,    // 12 IRCommunication
        Icons.Rounded.VpnKey,           // 13 MultiKeys
        Icons.Rounded.Bolt,             // 14 Energy
        Icons.Rounded.Scanner,          // 15 Scanner
        Icons.Rounded.Public,           // 16 WorldStar
        Icons.Rounded.Album,            // 17 CDRom
        Icons.Rounded.Monitor,          // 18 Monitor
        Icons.Rounded.Email,            // 19 EMail
        Icons.Rounded.Build,            // 20 Configuration
        Icons.Rounded.ContentPaste,     // 21 ClipboardReady
        Icons.Rounded.NoteAdd,          // 22 PaperNew
        Icons.Rounded.Tv,               // 23 Screen
        Icons.Rounded.FlashOn,          // 24 EnergyCareful
        Icons.Rounded.AllInbox,         // 25 EMailBox
        Icons.Rounded.Storage,          // 26 Disk
        Icons.Rounded.Storage,          // 27 Drive
        Icons.Rounded.Quiz,             // 28 PaperQ
        Icons.Rounded.Terminal,         // 29 TerminalEncrypted
        Icons.Rounded.Terminal,         // 30 Console
        Icons.Rounded.Print,            // 31 Printer
        Icons.Rounded.Apps,             // 32 ProgramIcons
        Icons.Rounded.PlayArrow,        // 33 Run
        Icons.Rounded.Settings,         // 34 Settings
        Icons.Rounded.Devices,          // 35 WorldComputer
        Icons.Rounded.Archive,          // 36 Archive
        Icons.Rounded.AccountBalance,   // 37 Homebanking
        Icons.Rounded.Storage,          // 38 DriveWindows
        Icons.Rounded.Schedule,         // 39 Clock
        Icons.Rounded.ManageSearch,     // 40 EMailSearch
        Icons.Rounded.Flag,             // 41 PaperFlag
        Icons.Rounded.Memory,           // 42 Memory
        Icons.Rounded.Delete,           // 43 TrashBin
        Icons.Rounded.StickyNote2,      // 44 Note
        Icons.Rounded.EventBusy,        // 45 Expired
        Icons.Rounded.Info,             // 46 Info
        Icons.Rounded.Inventory2,       // 47 Package
        Icons.Rounded.Folder,           // 48 Folder
        Icons.Rounded.FolderOpen,       // 49 FolderOpen
        Icons.Rounded.FolderZip,        // 50 FolderPackage
        Icons.Rounded.LockOpen,         // 51 LockOpen
        Icons.Rounded.Lock,             // 52 PaperLocked
        Icons.Rounded.CheckCircle,      // 53 Checked
        Icons.Rounded.Edit,             // 54 Pen
        Icons.Rounded.Image,            // 55 Thumbnail
        Icons.Rounded.MenuBook,         // 56 Book
        Icons.Rounded.List,             // 57 List
        Icons.Rounded.Person,           // 58 UserKey
        Icons.Rounded.Build,            // 59 Tool
        Icons.Rounded.Home,             // 60 Home
        Icons.Rounded.Star,             // 61 Star
        Icons.Rounded.Computer,         // 62 Tux
        Icons.Rounded.Create,           // 63 Feather
        Icons.Rounded.PhoneIphone,      // 64 Apple
        Icons.Rounded.MenuBook,         // 65 Wiki
        Icons.Rounded.AttachMoney,      // 66 Money
        Icons.Rounded.WorkspacePremium, // 67 Certificate
        Icons.Rounded.PhoneAndroid      // 68 BlackBerry
    )
}

fun keepassStandardIcon(iconId: Int): ImageVector? =
    keepassStandardIcons.getOrNull(iconId)
