import { FileNode, FileType } from './types';

// Simulated File System after "Decompilation"
export const MOCK_FILE_SYSTEM: FileNode[] = [
  {
    id: 'root',
    name: 'base_apk',
    type: FileType.FOLDER,
    isOpen: true,
    children: [
      {
        id: 'manifest',
        name: 'AndroidManifest.xml',
        type: FileType.XML,
        content: `<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.game">
    <application android:allowBackup="true" android:label="@string/app_name">
        <activity android:name=".MainActivity">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>`
      },
      {
        id: 'smali_folder',
        name: 'smali',
        type: FileType.FOLDER,
        children: [
          {
            id: 'com_folder',
            name: 'com',
            type: FileType.FOLDER,
            children: [
              {
                id: 'example_folder',
                name: 'example',
                type: FileType.FOLDER,
                children: [
                  {
                    id: 'game_folder',
                    name: 'game',
                    type: FileType.FOLDER,
                    children: [
                      {
                        id: 'MainActivity',
                        name: 'MainActivity.smali',
                        type: FileType.SMALI,
                        content: `.class public Lcom/example/game/MainActivity;
.super Landroid/app/Activity;

# instance fields
.field private isPremium:Z

.method public checkLicense()Z
    .locals 1

    .line 15
    iget-boolean v0, p0, Lcom/example/game/MainActivity;->isPremium:Z

    if-eqz v0, :cond_0

    const/4 v0, 0x1
    return v0

    :cond_0
    const/4 v0, 0x0
    return v0
.end method`
                      },
                      {
                        id: 'ShopActivity',
                        name: 'ShopActivity.smali',
                        type: FileType.SMALI,
                        content: `.class public Lcom/example/game/ShopActivity;
.super Landroid/app/Activity;

.method public buyItem(I)V
    .locals 2
    
    # Check if user has enough coins
    invoke-static {}, Lcom/example/game/UserManager;->getCoins()I
    move-result v0
    
    if-ge v0, p1, :cond_purchase
    
    return-void
    
    :cond_purchase
    # Proceed with transaction
    return-void
.end method`
                      }
                    ]
                  }
                ]
              }
            ]
          }
        ]
      },
      {
        id: 'res_folder',
        name: 'res',
        type: FileType.FOLDER,
        children: [
          { id: 'values', name: 'values', type: FileType.FOLDER, children: [] },
          { id: 'drawable', name: 'drawable', type: FileType.FOLDER, children: [] }
        ]
      },
      {
        id: 'lib_folder',
        name: 'lib',
        type: FileType.FOLDER,
        children: [
           { id: 'libnative', name: 'libnative.so', type: FileType.UNKNOWN, content: 'HEX_VIEW_MODE' }
        ]
      }
    ]
  }
];

export const MOCK_LOGS_STARTUP = [
  { level: 'INFO', message: 'Initializing Environment...', tool: 'System' },
  { level: 'INFO', message: 'Loaded Apktool v2.12.x', tool: 'Apktool' },
  { level: 'INFO', message: 'Loaded Baksmali v3.0.0', tool: 'Baksmali' },
  { level: 'INFO', message: 'Ghidra Native Analysis Engine Ready', tool: 'Ghidra' },
];
