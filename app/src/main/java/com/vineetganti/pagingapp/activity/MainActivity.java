package com.vineetganti.pagingapp.activity;

import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;

import com.bumptech.glide.RequestManager;
import com.vineetganti.pagingapp.R;
import com.vineetganti.pagingapp.adapter.MoviesAdapter;
import com.vineetganti.pagingapp.adapter.MoviesLoadStateAdapter;
import com.vineetganti.pagingapp.databinding.ActivityMainBinding;
import com.vineetganti.pagingapp.util.GridSpace;
import com.vineetganti.pagingapp.util.MovieComparator;
import com.vineetganti.pagingapp.util.Utils;
import com.vineetganti.pagingapp.viewmodel.MovieViewModel;

import androidx.paging.LoadState;
import android.util.Log;
import javax.inject.Inject;

import dagger.hilt.android.AndroidEntryPoint;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;

@AndroidEntryPoint
public class MainActivity extends AppCompatActivity {

    MovieViewModel mainActivityViewModel;
    ActivityMainBinding binding;
    MoviesAdapter moviesAdapter;
    private final CompositeDisposable disposable = new CompositeDisposable();

    @Inject
    RequestManager requestManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (Utils.API_KEY == null || Utils.API_KEY.isEmpty()) {
            Toast.makeText(this, "Error in API key", Toast.LENGTH_SHORT).show();
        }

        moviesAdapter = new MoviesAdapter(new MovieComparator(), requestManager);
        mainActivityViewModel = new ViewModelProvider(this).get(MovieViewModel.class);

        initRecyclerviewAndAdapter();

        moviesAdapter.addLoadStateListener(loadStates -> {
            if (loadStates.getRefresh() instanceof LoadState.Error) {
                Throwable error = ((LoadState.Error) loadStates.getRefresh()).getError();
                Log.e("MainActivity", "Paging Refresh Error: ", error);
            }
            if (loadStates.getAppend() instanceof LoadState.Error) {
                Throwable error = ((LoadState.Error) loadStates.getAppend()).getError();
                Log.e("MainActivity", "Paging Append Error: ", error);
            }
            return null;
        });

        //Subscribe to paging data
        disposable.add(mainActivityViewModel.moviePagingDataFlowable
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(moviePagingData -> {
                    moviesAdapter.submitData(getLifecycle(), moviePagingData);
                }));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        disposable.clear();
    }

    private void initRecyclerviewAndAdapter() {
        GridLayoutManager gridLayoutManager = new GridLayoutManager(this, 2);
        binding.recyclerViewMovies.setLayoutManager(gridLayoutManager);
        binding.recyclerViewMovies.addItemDecoration(new GridSpace(2, 20, true));

        binding.recyclerViewMovies.setAdapter(
                moviesAdapter.withLoadStateFooter(
                        new MoviesLoadStateAdapter(view -> moviesAdapter.retry())
                )
        );

        gridLayoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return (position == moviesAdapter.getItemCount() && moviesAdapter.getItemCount() > 0) ? 2 : 1;
            }
        });
    }
    }