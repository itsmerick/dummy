package com.example

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.data.database.FileEntity
import com.example.data.database.FileMetadata
import com.example.data.database.FolderEntity
import com.example.data.database.SettingsEntity
import com.example.data.telegram.TelegramSessionStatus
import com.example.ui.TeleDriveViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        val app = application as TeleDriveApplication

        setContent {
            MyApplicationTheme {
                val viewModel: TeleDriveViewModel = viewModel(
                    factory = TeleDriveViewModel.Factory(app.dao, app.telegramManager)
                )
                val isAuthenticated by viewModel.isAuthenticated.collectAsStateWithLifecycle()
                if (isAuthenticated) {
                    MainScreen(viewModel)
                } else {
                    LoginScreen(viewModel)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: TeleDriveViewModel) {
    val context = LocalContext.current
    var currentTab by remember { mutableStateOf("files") } // files, transfers, settings
    
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeTransfers by viewModel.activeTransfers.collectAsStateWithLifecycle()
    
    // File upload picker
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            viewModel.uploadSelectedFile(context, it)
            Toast.makeText(context, "Berhasil antre unggahan ke Telegram!", Toast.LENGTH_SHORT).show()
        }
    }

    // State modal untuk membuat folder
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    Scaffold(
        modifier = Modifier.fillMaxSize().testTag("main_scaffold"),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            BottomNavigationBar(
                activeTab = currentTab,
                onTabSelected = { currentTab = it }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header Dinamis berdasarkan tab aktif
                AppHeader(
                    currentTab = currentTab,
                    settings = settings,
                    searchQueryState = viewModel.searchQuery,
                    onSearchQueryChanged = { viewModel.updateSearchQuery(it) }
                )

                // Konten Tab Utama
                Box(modifier = Modifier.weight(1f)) {
                    when (currentTab) {
                        "files" -> FilesTabContent(
                            viewModel = viewModel,
                            onUploadClick = { filePickerLauncher.launch("*/*") },
                            onCreateFolderClick = { showCreateFolderDialog = true }
                        )
                        "transfers" -> TransfersTabContent(viewModel = viewModel)
                        "settings" -> SettingsTabContent(viewModel = viewModel)
                    }
                }
            }

            // Floating Transfer Banner Overlay for "File" tab
            if (currentTab == "files" && activeTransfers.isNotEmpty()) {
                val currentTransfer = activeTransfers.first()
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 24.dp)
                ) {
                    MiniTransferBanner(
                        file = currentTransfer,
                        activeTransfersCount = activeTransfers.size,
                        onCancelClick = { viewModel.deleteFile(currentTransfer.id) }
                    )
                }
            }
        }
    }

    // Create Folder Dialog
    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("Direktori Baru", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Folder ini dicadangkan otomatis ke channel Telegram aman dan terisolasi yang dibuat untuk Anda.", fontSize = 13.sp, color = OnSurfaceText, modifier = Modifier.padding(bottom = 8.dp))
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it },
                        label = { Text("Nama Direktori") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("folder_name_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newFolderName.isNotBlank()) {
                            viewModel.createFolder(newFolderName)
                            newFolderName = ""
                            showCreateFolderDialog = false
                            Toast.makeText(context, "Wadah penyimpanan terisolasi diinisialisasi", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.testTag("confirm_create_folder")
                ) {
                    Text("Buat")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
fun AppHeader(
    currentTab: String,
    settings: SettingsEntity,
    searchQueryState: StateFlow<String>,
    onSearchQueryChanged: (String) -> Unit
) {
    val searchQuery by searchQueryState.collectAsStateWithLifecycle()
    val title = when (currentTab) {
        "files" -> "Cloud Drive Saya"
        "transfers" -> "Transfer Aktif"
        "settings" -> "Pengaturan TeleDrive"
        else -> "TeleDrive (Made by rick)"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // Baris Status meniru indikator status template
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val statusColor = if (settings.isSimulationMode) SoftGreen else PrimaryBlue
            val statusLabel = if (settings.isSimulationMode) "Simulation Connected" else "MTProto Online"
            
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = OnSurfaceText.copy(alpha = 0.8f)
                )
            }
            Text(
                text = "Keep-Alive: Active",
                fontSize = 10.sp,
                color = OnSurfaceText.copy(alpha = 0.6f)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Large Title / Search Bar Combo
        if (currentTab == "files") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(SurfacePill)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = OnSurfaceText,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search in ${settings.chatName}...",
                            fontSize = 14.sp,
                            color = OnSurfaceText.copy(alpha = 0.7f)
                        )
                    }
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChanged,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            disabledBorderColor = Color.Transparent
                        ),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxSize()
                            .offset(y = (-4).dp)
                            .testTag("search_bar")
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { onSearchQueryChanged("") },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = OnSurfaceText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(PrimaryBlue),
                    contentAlignment = Alignment.Center
                ) {
                    val initial = if (settings.chatName.isNotEmpty()) settings.chatName.take(2).uppercase() else "TD"
                    Text(
                        text = initial,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
            // Static Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    Text(
                        text = title,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = OnBackgroundDark
                    )
                    Text(
                        text = "Made by rick",
                        fontSize = 12.sp,
                        color = OnBackgroundDark.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesTabContent(
    viewModel: TeleDriveViewModel,
    onUploadClick: () -> Unit,
    onCreateFolderClick: () -> Unit
) {
    val context = LocalContext.current
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val files by viewModel.currentFiles.collectAsStateWithLifecycle()
    val currentFolderId by viewModel.currentFolderId.collectAsStateWithLifecycle()

    var showFileDetailsDialog by remember { mutableStateOf<FileMetadata?>(null) }
    var fileToMove by remember { mutableStateOf<FileMetadata?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundSlate)
    ) {
        // Navigation / Breadcrumb Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (currentFolderId != 0) {
                    IconButton(
                        onClick = { viewModel.navigateUp() },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = OnBackgroundDark,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
                val currentFolder = folders.find { it.id == currentFolderId }
                Text(
                    text = currentFolder?.name ?: "Main Drive",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OnBackgroundDark
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Folder Options",
                    tint = OnBackgroundDark,
                    modifier = Modifier.size(16.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(
                    imageVector = Icons.Default.GridView,
                    contentDescription = "Grid Layout",
                    tint = OnSurfaceText,
                    modifier = Modifier.size(20.dp)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = "Sort Options",
                    tint = OnSurfaceText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
                .padding(horizontal = 16.dp)
        ) {
            // Drag-and-drop / Upload Dropzone Trigger
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .border(
                            width = 2.dp,
                            color = PrimaryBlue.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onUploadClick() }
                        .background(SecondaryPillBg.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.CloudUpload,
                            contentDescription = "Upload",
                            tint = PrimaryBlue,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Tap or Drag Files to Upload",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = OnSecondaryPillText
                        )
                        Text(
                            text = "Aria2c multi-connection streaming to Saved Messages",
                            fontSize = 10.sp,
                            color = OnSurfaceText.copy(alpha = 0.8f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Folder section (Only show folders if we are on the root level '0')
            if (currentFolderId == 0 && folders.isNotEmpty()) {
                item {
                    Text(
                        text = "Isolated Directories",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = OnSurfaceText,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                item {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp) // Bound the nested grid nicely
                    ) {
                        items(folders, key = { it.id }) { folder ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .combinedClickable(
                                        onClick = { viewModel.navigateToFolder(folder.id) },
                                        onLongClick = { viewModel.deleteFolder(folder.id) }
                                    )
                                    .background(ProgressTrack)
                                    .padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(SecondaryPillBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Folder,
                                        contentDescription = "Folder",
                                        tint = PrimaryBlue,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = folder.name,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            // Files Section header
            item {
                Text(
                    text = "Cloud Content",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = OnSurfaceText,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            if (files.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = "Empty",
                                tint = OnSurfaceText.copy(alpha = 0.4f),
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No files in this location yet",
                                fontSize = 13.sp,
                                color = OnSurfaceText.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            } else {
                item {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 2000.dp) // Dynamic height mapping
                    ) {
                        items(files, key = { it.id }) { file ->
                            val fileColor = getFileColorTheme(file.mimeType)
                            val fileIcon = getFileIcon(file.mimeType)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .combinedClickable(
                                        onClick = { showFileDetailsDialog = file },
                                        onLongClick = { viewModel.deleteFile(file.id) }
                                    )
                                    .background(Color.White)
                                    .border(1.dp, DividerGray.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                                    .padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(fileColor.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (file.mimeType.startsWith("image/") && file.localPath != null) {
                                        AsyncImage(
                                            model = file.localPath,
                                            contentDescription = file.name,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = fileIcon,
                                            contentDescription = "File Type",
                                            tint = fileColor,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = file.name,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = formatSize(file.size),
                                    fontSize = 9.sp,
                                    color = OnSurfaceText.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Dedicated Mini Control FAB for folders creation
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.BottomEnd
        ) {
            FloatingActionButton(
                onClick = { onCreateFolderClick() },
                containerColor = SecondaryPillBg,
                contentColor = OnSecondaryPillText,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("create_folder_fab")
            ) {
                Icon(
                    imageVector = Icons.Default.CreateNewFolder,
                    contentDescription = "New Folder",
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }

    // Detail Action Dialog
    showFileDetailsDialog?.let { file ->
        AlertDialog(
            onDismissRequest = { showFileDetailsDialog = null },
            title = { Text(file.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text("Size: ${formatSize(file.size)}", fontSize = 13.sp)
                    Text("Type: ${file.mimeType}", fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Pilih operasi:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFileDetailsDialog = null
                        // Stream File Download
                        viewModel.downloadFile(context, file.id) { bytes ->
                            if (bytes != null) {
                                // Save locally to show real success
                                try {
                                    val localFile = File(context.cacheDir, file.name)
                                    val fos = FileOutputStream(localFile)
                                    fos.write(bytes)
                                    fos.close()
                                    Toast.makeText(context, "Unduhan streaming berhasil disatukan! Path cache: ${localFile.name}", Toast.LENGTH_LONG).show()
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Berhasil mengunduh ${formatSize(bytes.size.toLong())}!", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(context, "Kesalahan koneksi streaming", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) {
                    Text("Streaming & Unduh")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            fileToMove = file
                            showFileDetailsDialog = null
                        }
                    ) {
                        Text("Pindahkan")
                    }
                    TextButton(
                        onClick = {
                            viewModel.deleteFile(file.id)
                            showFileDetailsDialog = null
                        }
                    ) {
                        Text("Hapus", color = SoftRed)
                    }
                }
            }
        )
    }

    fileToMove?.let { file ->
        AlertDialog(
            onDismissRequest = { fileToMove = null },
            title = { Text("Pindah File") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                    item {
                        TextButton(
                            onClick = {
                                viewModel.moveFile(file.id, 0)
                                fileToMove = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Root / Pesan Tersimpan", textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    items(folders, key = { it.id }) { folder ->
                        TextButton(
                            onClick = {
                                viewModel.moveFile(file.id, folder.id)
                                fileToMove = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(folder.name, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { fileToMove = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
fun TransfersTabContent(viewModel: TeleDriveViewModel) {
    val allFilesMetadata by viewModel.allFilesMetadata.collectAsStateWithLifecycle()
    val transfers = allFilesMetadata.filter { it.status != "SELESAI" }

    if (transfers.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundSlate),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.SwapVert,
                    contentDescription = "No Transfers",
                    tint = OnSurfaceText.copy(alpha = 0.4f),
                    modifier = Modifier.size(52.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "No active upload/download operations",
                    fontSize = 14.sp,
                    color = OnSurfaceText
                )
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundSlate)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(transfers, key = { it.id }) { file ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = SecondaryPillBg)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (file.status == "MENGUNDUH") Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                                    contentDescription = "Transfer Direction",
                                    tint = OnSecondaryPillText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = file.status,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OnSecondaryPillText,
                                    modifier = Modifier
                                        .background(Color.White.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            IconButton(onClick = { viewModel.deleteFile(file.id) }, modifier = Modifier.size(24.dp)) {
                                Icon(imageVector = Icons.Default.Close, contentDescription = "Batal", tint = OnSecondaryPillText)
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = file.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = OnSecondaryPillText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        // Linear progress indicator
                        LinearProgressIndicator(
                            progress = { file.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = PrimaryBlue,
                            trackColor = Color.White.copy(alpha = 0.4f)
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${formatSize((file.size * file.progress).toLong())} of ${formatSize(file.size)}",
                                fontSize = 10.sp,
                                color = OnSecondaryPillText
                            )
                            Text(
                                text = file.speed,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = OnSecondaryPillText
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsTabContent(viewModel: TeleDriveViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val sessionStatus by viewModel.sessionStatus.collectAsStateWithLifecycle()

    var token by remember(settings) { mutableStateOf(settings.botToken) }
    var chatName by remember(settings) { mutableStateOf(settings.chatName) }
    var chatId by remember(settings) { mutableStateOf(settings.mainChatId) }
    var simulationMode by remember(settings) { mutableStateOf(settings.isSimulationMode) }

    var showLogoutConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundSlate)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Session Status Header Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = when (sessionStatus) {
                        is TelegramSessionStatus.Connected -> PrimaryBlue
                        is TelegramSessionStatus.Error -> SoftRed
                        is TelegramSessionStatus.SimulationMode -> SecondaryPillBg
                        is TelegramSessionStatus.Checking -> Color.White
                        else -> Color.White
                    }
                )
            ) {
                val isDarkBg = sessionStatus is TelegramSessionStatus.Connected || 
                        sessionStatus is TelegramSessionStatus.Error
                val contentColor = if (isDarkBg) Color.White else OnSurfaceText

                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Telegram MTProto Status",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = contentColor.copy(alpha = 0.8f)
                        )
                        
                        // Status Badge Icon / Loader
                        when (sessionStatus) {
                            is TelegramSessionStatus.Checking -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = PrimaryBlue
                                )
                            }
                            is TelegramSessionStatus.Connected -> {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Connected",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            is TelegramSessionStatus.Error -> {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = "Error",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            is TelegramSessionStatus.SimulationMode -> {
                                Icon(
                                    imageVector = Icons.Default.Bolt,
                                    contentDescription = "Simulation Active",
                                    tint = OnSecondaryPillText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            else -> {
                                Icon(
                                    imageVector = Icons.Default.CloudOff,
                                    contentDescription = "Idle",
                                    tint = OnSurfaceText.copy(alpha = 0.5f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = when (sessionStatus) {
                            is TelegramSessionStatus.Connected -> "Connected via Bot API"
                            is TelegramSessionStatus.Error -> "Connection Failure"
                            is TelegramSessionStatus.SimulationMode -> "Simulation Mode Active"
                            is TelegramSessionStatus.Checking -> "Connecting..."
                            else -> "Inactive Session"
                        },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Description / Dynamic Information
                    when (val currentStatus = sessionStatus) {
                        is TelegramSessionStatus.Connected -> {
                            Text(
                                text = "• Bot identity: ${currentStatus.botName} (@${currentStatus.botUsername})\n" +
                                       "• Target chat: ${currentStatus.chatId}\n" +
                                       "• Multi-thread concurrent upload limit: 3 parallel streams\n" +
                                       "• Dynamic sliding-window speed control: Enabled\n" +
                                       "• Token Auth session: Reused persistently",
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                        is TelegramSessionStatus.Error -> {
                            Text(
                                text = "Failed to establish a valid session with Telegram Bot API.\n" +
                                       "Reason: ${currentStatus.message}",
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                        is TelegramSessionStatus.SimulationMode -> {
                            Text(
                                text = "• Connection Keep-Alive: Continuous (Active)\n" +
                                       "• Multi-thread concurrent upload limit: 8 parallel streams\n" +
                                       "• Dynamic sliding-window speed control: Enabled\n" +
                                       "• Token Auth session: Reused persistently",
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = OnSecondaryPillText.copy(alpha = 0.85f)
                            )
                        }
                        is TelegramSessionStatus.Checking -> {
                            Text(
                                text = "Sending secure test ping to api.telegram.org...\n" +
                                       "Please wait, verifying authorization credentials.",
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = OnSurfaceText.copy(alpha = 0.7f)
                            )
                        }
                        else -> {
                            Text(
                                text = "Your credentials have not been verified yet.\n" +
                                       "Configure a valid Telegram Bot Token below to activate cloud hosting.",
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = OnSurfaceText.copy(alpha = 0.7f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Reconnect & Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.refreshSessionStatus()
                                Toast.makeText(context, "Menyegarkan koneksi secara asinkron...", Toast.LENGTH_SHORT).show()
                            },
                            enabled = sessionStatus !is TelegramSessionStatus.Checking,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isDarkBg) Color.White.copy(alpha = 0.25f) else PrimaryBlue,
                                contentColor = if (isDarkBg) Color.White else Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .testTag("reconnect_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = "Sync",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Hubungkan Ulang", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        if (!simulationMode) {
                            Button(
                                onClick = { viewModel.revokeSession() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isDarkBg) Color.White.copy(alpha = 0.15f) else SoftRed.copy(alpha = 0.1f),
                                    contentColor = if (isDarkBg) Color.White else SoftRed
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .testTag("logout_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = "Logout",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Cabut Sesi MTProto", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Credentials Settings Section
        item {
            Text(
                text = "Credentials & Auth Configurations",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = OnSurfaceText
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Simulation Switch
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mode Demonstrasi", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Simulasikan pemisahan koneksi gaya aria2c yang cepat tanpa kredensial.", fontSize = 11.sp, color = OnSurfaceText)
                        }
                        Switch(
                            checked = simulationMode,
                            onCheckedChange = { simulationMode = it },
                            modifier = Modifier.testTag("simulation_switch")
                        )
                    }

                    HorizontalDivider(color = DividerGray.copy(alpha = 0.5f))

                    // Token input
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("Token Bot Telegram (@BotFather)") },
                        placeholder = { Text("contoh, 123456:ABC-def...") },
                        singleLine = true,
                        enabled = !simulationMode,
                        modifier = Modifier.fillMaxWidth().testTag("token_input")
                    )

                    // Target Chat name
                    OutlinedTextField(
                        value = chatName,
                        onValueChange = { chatName = it },
                        label = { Text("Nama Drive / Direktori") },
                        placeholder = { Text("contoh Pesan Tersimpan Saya") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("chat_name_input")
                    )

                    // Target Chat ID
                    OutlinedTextField(
                        value = chatId,
                        onValueChange = { chatId = it },
                        label = { Text("ID Obrolan / Channel Telegram") },
                        placeholder = { Text("contoh -100123456789 atau user_id") },
                        singleLine = true,
                        enabled = !simulationMode,
                        modifier = Modifier.fillMaxWidth().testTag("chat_id_input")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = {
                            viewModel.saveSettings(token, chatName, chatId, simulationMode)
                            Toast.makeText(context, "Konfigurasi berhasil diperbarui", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_settings_button")
                    ) {
                        Text("Simpan & Terapkan Konfigurasi")
                    }
                }
            }
        }
    }

    // Secure Logout Confirmation Dialog
    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text("Logout Aman", fontWeight = FontWeight.Bold) },
            text = { Text("Yakin ingin menghapus Token Bot Telegram dan kredensial koneksi dari penyimpanan lokal dengan aman?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.logout()
                        showLogoutConfirm = false
                        Toast.makeText(context, "Berhasil menghapus konfigurasi dan keluar", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SoftRed)
                ) {
                    Text("Konfirmasi Keluar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
fun MiniTransferBanner(
    file: FileEntity,
    activeTransfersCount: Int,
    onCancelClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SecondaryPillBg)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = "Bolt",
                        tint = OnSecondaryPillText,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "STREAMING UPLOAD",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = OnSecondaryPillText,
                        letterSpacing = 1.sp
                    )
                }
                Text(
                    text = "$activeTransfersCount Active Connections",
                    fontSize = 9.sp,
                    color = OnSecondaryPillText.copy(alpha = 0.7f)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = file.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = OnSecondaryPillText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))

            // Progress bar
            LinearProgressIndicator(
                progress = { file.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = PrimaryBlue,
                trackColor = Color.White.copy(alpha = 0.3f)
            )

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${formatSize((file.size * file.progress).toLong())} of ${formatSize(file.size)}",
                    fontSize = 9.sp,
                    color = OnSecondaryPillText.copy(alpha = 0.8f)
                )
                Text(
                    text = file.speed,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = OnSecondaryPillText
                )
            }
        }
    }
}

@Composable
fun BottomNavigationBar(
    activeTab: String,
    onTabSelected: (String) -> Unit
) {
    Column {
        HorizontalDivider(color = DividerGray.copy(alpha = 0.7f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .background(BackgroundSlate)
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavBarItem(
                label = "File",
                iconSelected = Icons.Filled.Folder,
                iconUnselected = Icons.Outlined.Folder,
                isSelected = activeTab == "files",
                onClick = { onTabSelected("files") }
            )
            NavBarItem(
                label = "Transfer",
                iconSelected = Icons.Filled.SwapVert,
                iconUnselected = Icons.Outlined.SwapVert,
                isSelected = activeTab == "transfers",
                onClick = { onTabSelected("transfers") }
            )
            NavBarItem(
                label = "Pengaturan",
                iconSelected = Icons.Filled.Settings,
                iconUnselected = Icons.Outlined.Settings,
                isSelected = activeTab == "settings",
                onClick = { onTabSelected("settings") }
            )
        }
    }
}

@Composable
fun NavBarItem(
    label: String,
    iconSelected: ImageVector,
    iconUnselected: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (isSelected) SecondaryPillBg else Color.Transparent)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isSelected) iconSelected else iconUnselected,
                contentDescription = label,
                tint = if (isSelected) OnSecondaryPillText else OnSurfaceText.copy(alpha = 0.7f),
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) OnSecondaryPillText else OnSurfaceText.copy(alpha = 0.7f)
        )
    }
}

// Helpers
fun formatSize(size: Long): String {
    if (size <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (Math.log10(size.toDouble()) / Math.log10(1024.0)).toInt()
    return DecimalFormat("#,##0.#").format(size / Math.pow(1024.0, digitGroups.toDouble())) + " " + units[digitGroups]
}

fun getFileColorTheme(mimeType: String): Color {
    return when {
        mimeType.startsWith("image/") -> Color(0xFF0061A4)
        mimeType.startsWith("video/") -> Color(0xFF386A20)
        mimeType.startsWith("audio/") -> Color(0xFF8B4F00)
        mimeType == "application/pdf" -> SoftRed
        mimeType.contains("zip") || mimeType.contains("tar") || mimeType.contains("rar") -> Color(0xFF5F5B12)
        else -> OnSurfaceText
    }
}

fun getFileIcon(mimeType: String): ImageVector {
    return when {
        mimeType.startsWith("image/") -> Icons.Default.Image
        mimeType.startsWith("video/") -> Icons.Default.VideoFile
        mimeType.startsWith("audio/") -> Icons.Default.AudioFile
        mimeType == "application/pdf" -> Icons.Default.PictureAsPdf
        mimeType.contains("zip") || mimeType.contains("tar") || mimeType.contains("rar") -> Icons.Default.FolderZip
        else -> Icons.Default.Description
    }
}

@Composable
fun LoginScreen(viewModel: TeleDriveViewModel) {
    val step by viewModel.loginStep.collectAsStateWithLifecycle()
    
    var apiId by remember { mutableStateOf("") }
    var apiHash by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Box(
        modifier = Modifier.fillMaxSize().background(BackgroundSlate),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.padding(24.dp).fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.CloudQueue, contentDescription = "Logo", tint = PrimaryBlue, modifier = Modifier.size(64.dp))
                Spacer(modifier = Modifier.height(16.dp))
                Text("Otorisasi Telegram", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = OnSurfaceText)
                Spacer(modifier = Modifier.height(8.dp))

                when (step) {
                    com.example.ui.LoginStep.PHONE -> {
                        Text("Masukkan kredensial API Telegram dan nomor telepon Anda.", fontSize = 14.sp, color = OnSurfaceText.copy(alpha = 0.7f), textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedTextField(
                            value = apiId, onValueChange = { apiId = it },
                            label = { Text("API ID") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = apiHash, onValueChange = { apiHash = it },
                            label = { Text("API Hash") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = phone, onValueChange = { phone = it },
                            label = { Text("Nomor Telepon (+62...)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { viewModel.startLogin(apiId, apiHash, phone) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = apiId.isNotEmpty() && apiHash.isNotEmpty() && phone.isNotEmpty()
                        ) {
                            Text("Minta Kode")
                        }
                    }
                    com.example.ui.LoginStep.CODE -> {
                        Text("Kode telah dikirim melalui Telegram. Silakan masukkan di bawah.", fontSize = 14.sp, color = OnSurfaceText.copy(alpha = 0.7f), textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedTextField(
                            value = code, onValueChange = { code = it },
                            label = { Text("Kode Login") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { viewModel.submitCode(code) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = code.isNotEmpty()
                        ) {
                            Text("Verifikasi Kode")
                        }
                    }
                    com.example.ui.LoginStep.PASSWORD -> {
                        Text("Verifikasi Dua Langkah aktif. Silakan masukkan kata sandi Anda.", fontSize = 14.sp, color = OnSurfaceText.copy(alpha = 0.7f), textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedTextField(
                            value = password, onValueChange = { password = it },
                            label = { Text("Kata Sandi") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { viewModel.submitPassword(password) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = password.isNotEmpty()
                        ) {
                            Text("Selesaikan Login")
                        }
                    }
                }
            }
        }
    }
}
